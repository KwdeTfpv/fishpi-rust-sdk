package dev.fishpi.mobile.feature.chat

import dev.fishpi.mobile.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

internal class RoomWrites(
    private val handle: Long,
    private val scope: CoroutineScope,
    private val notice: (RoomWritePrompt?) -> Unit,
    private val error: (String) -> Unit,
) {
    private class Attempt(
        val label: String,
        val summary: String,
        val execute: suspend (Boolean) -> JSONObject,
        val abandon: suspend () -> Unit,
        val done: (JSONObject?) -> Unit,
        var confirm: Boolean = false,
    )
    private var pending: Attempt? = null
    private var running = false
    private var work: Job? = null
    val busy get() = pending != null
    val awaitingDecision get() = prompt != null

    init {
        scope.launch {
            try { awaitCancellation() } finally {
                withContext(NonCancellable) {
                    work?.join()
                    pending?.let { discard(it) }
                }
            }
        }
    }

    fun start(label: String, call: RoomCall, body: JSONObject, prepared: Boolean = false, done: (JSONObject?) -> Unit) {
        if (busy) { error("请先处理未决操作"); done(null); return }
        val key = UUID.randomUUID().toString()
        body.put("key", key)
        var ready = false
        val moneyLabel = if (body.optString("type") in setOf("average", "specify")) "每份积分" else "积分"
        val summary = listOf(
            "id" to "编号", "replyTo" to "回复", "content" to "正文", "text" to "话题", "value" to "表态",
            "group" to "分组", "name" to "名称", "type" to "红包类型", "money" to moneyLabel, "count" to "份数",
            "recipientIds" to "收件人", "gesture" to "出拳", "message" to "留言",
        )
            .mapNotNull { (field, title) ->
                if (body.isNull(field)) return@mapNotNull null
                val value = if (field == "gesture") listOf("石头", "剪刀", "布").getOrNull(body.optInt(field)) else body.optString(field)
                value?.takeUnless { it.isBlank() || it == "[]" }?.let { "$title：$it" }
            }.joinToString("\n")
        pending = Attempt(label, summary, { confirm ->
            if (!prepared) call.read(handle, body) else {
                if (!ready) { call.read(handle, body); ready = true }
                RoomMessagesNative::submit.read(handle, roomBody("key" to key, "confirm" to confirm))
            }
        }, { if (prepared) RoomMessagesNative::discard.read(handle, roomBody("key" to key)) }, done)
        proceed()
    }

    private var prompt: RoomWritePrompt? = null

    private fun ask(a: Attempt, title: String, reason: String, action: String?) {
        prompt = RoomWritePrompt(UUID.randomUUID().toString(), title, listOf(reason, a.summary).filter(String::isNotBlank).joinToString("\n\n"), action)
        notice(prompt)
    }

    fun resolve(id: String, proceed: Boolean) {
        val shown = prompt ?: return
        if (shown.id != id || running || (proceed && shown.action == null)) return
        prompt = null
        if (proceed) this.proceed() else abandon()
    }

    private fun proceed() {
        val a = pending ?: return
        if (running) return
        running = true
        notice(null)
        work = scope.launch {
            try {
                val receipt = try { a.execute(a.confirm) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    if (e.roomUnknown()) {
                        ask(a, "${a.label} · 回执未知", "${e.roomReason()}。请先核对记录。继续会用原参数和原幂等键重新提交，可能完成操作或扣款。放弃不会撤销已生效的操作，请勿重复提交。", "继续提交")
                    } else {
                        if (discard(a)) finish(a, null)
                        error(e.roomReason())
                    }
                    return@launch
                }
                if (receipt.optBoolean("confirmation")) {
                    a.confirm = true
                    val message = receipt.optString("message").ifBlank { "服务端要求再次确认本次操作。" }
                    ask(a, "再次确认${a.label}", "$message\n继续将使用原请求及原幂等键。", "确认继续")
                } else finish(a, receipt)
            } finally { running = false }
        }
    }

    private fun abandon() {
        val a = pending ?: return
        if (running) return
        running = true
        notice(null)
        work = scope.launch {
            try { if (discard(a)) finish(a, null) } finally { running = false }
        }
    }

    private suspend fun discard(a: Attempt): Boolean = try {
        a.abandon()
        true
    } catch (e: CancellationException) { throw e } catch (e: Exception) {
        ask(a, "未能释放${a.label}请求", e.roomReason(), null)
        false
    }

    private fun finish(a: Attempt, receipt: JSONObject?) {
        pending = null
        try { a.done(receipt) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            error(if (receipt == null) e.roomReason() else "${a.label}已有回执，更新页面失败：${e.roomReason()}")
        }
    }
}
