package dev.fishpi.mobile.feature.profile

import android.content.Context
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.data.MemberIdentity
import dev.fishpi.mobile.data.MemberProfiles
import dev.fishpi.mobile.data.TransferJournal
import dev.fishpi.mobile.data.TransferOrder
import dev.fishpi.mobile.data.TransferRecord
import dev.fishpi.mobile.data.account.AccountFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException

internal enum class TransferStep { Draft, Confirm, Recover, Receipt }
internal data class TransferReviewState(
    val payer: String, val lockedName: String?, val step: TransferStep = TransferStep.Draft,
    val busy: Boolean = false, val ready: Boolean = false, val error: String? = null,
    val recipient: String = "", val recipientId: String = "", val amount: Long? = null, val memo: String? = null,
    val key: String? = null, val receiptId: String? = null, val received: Long? = null, val fee: Long? = null,
    val mismatched: Boolean = false,
)

internal class TransferReview(context: Context, session: AppSession, private val locked: MemberIdentity?) {
    private val owner = session.user.userId
    private val member = MemberProfiles(session.handle)
    private val journal = TransferJournal(context,session)
    private val empty = TransferReviewState("@${session.user.userName}（$owner）",locked?.name)
    private val model = MutableStateFlow(empty)
    val state = model.asStateFlow()
    private var record: TransferRecord? = null
    private var preview: TransferOrder? = null

    suspend fun inspect() {
        if (model.value.busy) return
        model.value = empty.copy(busy=true)
        try { restore() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { model.value = empty.copy(error=profileError(e,"无法读取本机转账记录")) }
    }
    private suspend fun restore() {
        record = journal.inspect()
        preview = null
        update()
    }
    private fun update() {
        val order = record?.order ?: preview
        val receipt = record?.receipt
        model.value = empty.copy(ready=true, step=when {
            receipt != null -> TransferStep.Receipt
            record != null -> TransferStep.Recover
            preview != null -> TransferStep.Confirm
            else -> TransferStep.Draft
        }, recipient=receipt?.recipient ?: order?.recipient.orEmpty(), recipientId=receipt?.recipientId ?: order?.recipientId.orEmpty(),
            amount=order?.amount,memo=receipt?.memo ?: order?.memo,key=record?.order?.key,receiptId=receipt?.id,
            received=receipt?.received,fee=receipt?.fee,mismatched=receipt != null && receipt.recipientId != order?.recipientId)
    }
    private suspend fun execute(block: suspend () -> Unit): Boolean {
        if (model.value.busy || !model.value.ready) return false
        model.update { it.copy(busy=true,error=null) }
        return try { block(); update(); true }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            try { restore(); model.update { it.copy(error=profileError(e,"操作未获确认")) } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { model.value=empty.copy(error=profileError(e,"无法核对本机记录，请勿另行转账")) }
            false
        }
    }
    suspend fun prepare(name: String, total: Long, memo: String) = execute {
        if (record != null || preview != null || !valid(name,total,memo)) throw IOException("转账资料无效或记录已变更")
        val user = member.identity(name.trim())
        if (user.id == owner) throw IOException("不能转账给当前账号")
        if (locked != null && user.id != locked.id) throw IOException("收款用户已变更，请返回资料页重新核对")
        preview = TransferOrder(user.name,user.id,total,memo.trim().ifEmpty { null })
    }
    fun edit() { if (!model.value.busy && model.value.step == TransferStep.Confirm) { preview=null; update() } }
    suspend fun confirm() = execute {
        val order = record?.order ?: preview ?: throw IOException("没有已核对的转账")
        if (record?.receipt != null) throw IOException("本次转账已有回执")
        val now = try { member.identity(order.recipient) }
            catch (e: AccountFailure) {
                if (record == null || e.status != 404) throw e
                null
            }
        if (now != null && now.id != order.recipientId) throw IOException("原用户名已属于不同账号，不再提交；请人工对账")
        val receipt = journal.send(order,record != null)
        record=TransferRecord(order,receipt); preview=null
    }
    suspend fun acknowledge() = execute {
        val saved = record ?: throw IOException("没有待核对记录")
        journal.acknowledge(saved); record=null
    }
    companion object {
        private val recipientPattern = Regex("[A-Za-z0-9_-]{1,64}")
        fun valid(name: String, amount: Long?, memo: String): Boolean = recipientPattern.matches(name.trim()) && amount != null && amount >= 2 && memo.trim().let { it.codePointCount(0,it.length) <= 128 }
    }
}
