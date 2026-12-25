package dev.fishpi.mobile.feature.chat

import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.feature.redpacket.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray

internal class RoomPacketComposer(
    private val handle: Long,
    private val userId: String,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<RoomPacketState>,
    private val writes: RoomWrites,
    private val store: SessionStore,
    private val appearance: AppearanceRepository,
    private val error: (String) -> Unit,
    private val info: (String) -> Unit,
    private val reconcile: (String) -> Unit,
) {
    private var catalog: Job? = null
    private var account: Job? = null
    private var search: Job? = null

    fun open() {
        if (state.value.form.isSending || state.value.composerOpen) return
        val hidden = store.gestureSendReminderHidden(userId)
        state.update {
            it.copy(composerOpen = true, form = it.form.copy(
                gestureReminderHidden = hidden, canRememberGestureChoice = userId.isNotBlank(),
                balance = null, membershipActive = null, membershipKnown = false,
            ))
        }
        loadTypes()
        account = scope.launch {
            launch {
                try {
                    val data = RoomMessagesNative::balance.read(handle)
                    edit { copy(balance = data.takeUnless { it.isNull("balance") }?.getLong("balance")) }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { error(e.roomReason()) }
            }
            launch {
                try {
                    val active = appearance.membership().active
                    edit { copy(membershipActive = active, membershipKnown = true) }
                } catch (e: CancellationException) { throw e } catch (_: Exception) {
                    edit { copy(membershipActive = null, membershipKnown = false) }
                }
            }
        }
    }

    private fun edit(change: RedPacketFormState.() -> RedPacketFormState) {
        state.update { it.copy(form = it.form.change()) }
    }

    fun dispatch(action: RedPacketAction) {
        val current = state.value
        if (!current.composerOpen || current.form.isSending) return
        when (action) {
            RedPacketAction.Dismiss -> {
                catalog?.cancel()
                account?.cancel()
                search?.cancel()
                state.update { it.copy(composerOpen = false, search = ReceiverSearch()) }
            }
            RedPacketAction.RetryCatalog -> if (current.types.isEmpty() && !current.catalogLoading) loadTypes()
            is RedPacketAction.TypeChanged -> if (action.value in current.types && action.value != current.form.type) {
                search?.cancel()
                state.update { it.withPacketType(action.value) }
            }
            is RedPacketAction.MoneyChanged -> edit { copy(money = action.value, moneyError = null) }
            is RedPacketAction.CountChanged -> edit { copy(count = action.value, countError = null) }
            is RedPacketAction.MessageChanged -> edit { copy(message = action.value) }
            is RedPacketAction.GesturePicked -> if (action.value in 0..2) edit { copy(gesture = action.value) }
            is RedPacketAction.SearchReceivers -> if (current.form.type == RedPacketTypeSpecify) searchReceivers(action.query)
            is RedPacketAction.ToggleReceiver -> if (current.form.type == RedPacketTypeSpecify) toggleReceiver(action.id)
            RedPacketAction.RestoreGestureReminder -> {
                store.setGestureSendReminderHidden(userId, false)
                edit { copy(gestureReminderHidden = false) }
            }
            is RedPacketAction.ConfirmSend -> send(action)
        }
    }

    private fun loadTypes() {
        catalog?.cancel()
        state.update { it.copy(types = emptyMap(), catalogLoading = true, catalogStatus = "正在读取红包类型…") }
        catalog = scope.launch {
            try {
                val response = RoomMessagesNative::packetTypes.read(handle)
                val allowed = response.getBoolean("create")
                val types = response.getJSONArray("list").mapObjects { it.getString("id") to it.getString("name") }
                    .filter { allowed && it.first in supportedPackets }.toMap()
                val status = when {
                    !allowed -> "当前账号暂不能创建红包"
                    types.isEmpty() -> "暂无客户端支持的红包类型"
                    else -> ""
                }
                state.update { current ->
                    val selected = current.form.type.takeIf { it in types } ?: types.keys.firstOrNull() ?: current.form.type
                    current.withPacketType(selected).copy(types = types, catalogLoading = false, catalogStatus = status)
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                state.update { it.copy(catalogLoading = false, catalogStatus = "读取红包类型失败：${e.roomReason()}") }
            }
        }
    }

    private fun searchReceivers(query: String) {
        search?.cancel()
        val prefix = query.trim()
        state.update { it.copy(search = ReceiverSearch(query, loading = prefix.isNotEmpty())) }
        if (prefix.isEmpty()) return
        search = scope.launch {
            delay(250)
            val result = try {
                val matches = searchRoomUsers(handle, prefix).filter { it.id.isNotBlank() && it.id != userId }
                    .distinctBy { it.id }.take(10)
                ReceiverSearch(query, matches = matches)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                ReceiverSearch(query, error = "搜索用户失败：${e.roomReason()}")
            }
            state.update { if (it.search.query == query && it.search.loading) it.copy(search = result) else it }
        }
    }

    private fun toggleReceiver(id: String) {
        val current = state.value
        val adding = id !in current.recipients
        val next = if (adding) {
            val user = current.search.matches.firstOrNull { it.id == id } ?: return
            search?.cancel()
            current.recipients + (id to user)
        } else current.recipients - id
        state.update {
            it.copy(recipients = next, search = if (adding) ReceiverSearch() else it.search,
                form = it.form.copy(receivers = next.keys.joinToString(" "), receiversError = null))
        }
    }

    private fun send(action: RedPacketAction.ConfirmSend) {
        val current = state.value
        val form = action.form
        if (writes.busy) { error("请先处理未决操作"); return }
        if (form.type !in current.types || current.form != form) { error("红包信息已变更，请重新确认"); return }
        val accepted = action.acceptLoss || form.directSend
        if (form.requiresRiskAcceptance && !accepted) { error("请先确认积分损失风险"); return }
        if (form.type == RedPacketTypeSpecify && userId in form.recipientIds()) { error("专属红包只能指定其他用户"); return }
        val v = RedPacketFormValidator.validate(form)
        if (!v.isValid) {
            edit { copy(moneyError = v.moneyError, countError = v.countError, receiversError = v.receiversError) }
            error(v.firstError ?: "红包表单有误")
            return
        }
        val gesture = form.type == RedPacketTypeRockPaperScissors
        val hide = gesture && action.acceptLoss && action.hideNextTime && form.canRememberGestureChoice
        if (hide) store.setGestureSendReminderHidden(userId, true)
        search?.cancel()
        state.update {
            it.copy(composerOpen = false, search = ReceiverSearch(),
                form = form.copy(isSending = true, gestureReminderHidden = hide || form.gestureReminderHidden))
        }
        val body = roomBody(
            "type" to form.type, "message" to form.message, "money" to v.money, "count" to v.count,
            "gesture" to form.gesture.takeIf { gesture },
            "recipientIds" to JSONArray(form.recipientIds()).takeIf { form.type == RedPacketTypeSpecify },
            "riskAccepted" to accepted,
        )
        writes.start("发放红包", RoomMessagesNative::createPacket, body) { receipt ->
            state.update {
                if (receipt == null) it.copy(composerOpen = true, form = it.form.copy(isSending = false))
                else it.copy(recipients = emptyMap(), form = it.form.copy(isSending = false, receivers = "", receiversError = null))
            }
            if (receipt != null) {
                account?.cancel()
                info("红包发送成功")
                reconcile(receipt.getString("id"))
            }
        }
    }
}
