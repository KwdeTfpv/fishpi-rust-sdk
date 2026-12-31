package dev.fishpi.mobile.feature.chat

import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.feature.redpacket.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

internal val supportedPackets = setOf(RedPacketTypeRandom, RedPacketTypeAverage, RedPacketTypeSpecify, RedPacketTypeHeartbeat, RedPacketTypeRockPaperScissors)

internal class RoomPackets(
    private val handle: Long,
    private val userId: String,
    private val scope: CoroutineScope,
    private val writes: RoomWrites,
    private val store: SessionStore,
    appearance: AppearanceRepository,
    private val error: (String) -> Unit,
    private val info: (String) -> Unit,
    reconcile: (String) -> Unit,
    private val findMessage: (String) -> ChatRoomMessage?,
    private val clearJump: (String) -> Unit,
) {
    private val mutable = MutableStateFlow(
        RoomPacketState(gestureClaimReminderHidden = store.gestureClaimReminderHidden(userId)),
    )
    val state = mutable.asStateFlow()
    val composer = RoomPacketComposer(handle, userId, scope, mutable, writes, store, appearance, error, info, reconcile)
    private var reading: Job? = null
    private val detailOnly = linkedSetOf<String>()

    fun markDetailOnly(id: String) {
        detailOnly.add(id)
        if (detailOnly.size > 512) detailOnly.remove(detailOnly.first())
        clearJump(id)
    }

    fun canClaim(message: ChatRoomMessage): Boolean {
        val packet = message.redPacket ?: return false
        return !message.unavailable && message.oId !in detailOnly && packet.type in supportedPackets &&
            packet.openable && !packet.finished && packet.got < packet.count &&
            packet.who.none { it.userId.isNotBlank() && it.userId == userId } &&
            !(packet.type == RedPacketTypeRockPaperScissors && message.authorId == userId)
    }

    private fun current(source: ChatRoomMessage): ChatRoomMessage? {
        val original = source.redPacket ?: return null
        val row = findMessage(source.oId)
        val packet = row?.redPacket
        if (row == null || row.unavailable || packet == null || row.oId.isBlank() ||
            packet.oId.ifBlank { row.oId } != row.oId || packet.type != original.type ||
            row.authorId != source.authorId || packet.money != original.money) {
            error("红包已变更，请刷新消息后重试")
            return null
        }
        return row
    }

    fun click(message: ChatRoomMessage) {
        val row = current(message) ?: return
        val packet = row.redPacket ?: return
        if (state.value.claimingId == row.oId && !writes.awaitingDecision) return
        clearJump(row.oId)
        if (!canClaim(row) || packet.needGesture || packet.type == RedPacketTypeRockPaperScissors ||
            state.value.claimingId == row.oId) {
            openDetail(row)
            return
        }
        if (writes.busy) { error("请先处理未决操作"); return }
        if (packet.type == RedPacketTypeHeartbeat && !store.heartbeatRiskHidden(userId)) {
            mutable.update { it.copy(packetRiskPrompt = row) }
            return
        }
        claim(row, riskAccepted = packet.type == RedPacketTypeHeartbeat)
    }

    fun confirmHeartbeatRisk(hideWarning: Boolean) {
        val source = state.value.packetRiskPrompt ?: return
        cancelHeartbeatRisk()
        val row = current(source) ?: return
        if (row.redPacket?.type != RedPacketTypeHeartbeat) return
        if (!canClaim(row)) { openDetail(row); return }
        if (writes.busy) { error("请先处理未决操作"); return }
        if (hideWarning) store.hideHeartbeatRisk(userId)
        claim(row, riskAccepted = true)
    }

    fun cancelHeartbeatRisk() {
        mutable.update { it.copy(packetRiskPrompt = null) }
    }

    fun restoreGestureClaimReminder() = setGestureClaimReminderHidden(false)

    private fun setGestureClaimReminderHidden(hidden: Boolean) {
        if (userId.isBlank()) return
        store.setGestureClaimReminderHidden(userId, hidden)
        mutable.update { it.copy(gestureClaimReminderHidden = hidden) }
    }

    fun claimGesture(message: ChatRoomMessage, gesture: Int, acceptLoss: Boolean, hideNextTime: Boolean) {
        val row = current(message) ?: return
        if (row.redPacket?.type != RedPacketTypeRockPaperScissors || gesture !in 0..2) return
        if (row.authorId.isNotBlank() && row.authorId == userId) { error("不能领取自己发出的猜拳红包"); return }
        if (state.value.claimingId == row.oId && !writes.awaitingDecision) return
        if (!canClaim(row) || state.value.claimingId == row.oId) { openDetail(row); return }
        if (!acceptLoss && !state.value.gestureClaimReminderHidden) { error("请重新出拳并确认积分损失风险"); return }
        if (writes.busy) { error("请先处理未决操作"); return }
        if (acceptLoss && hideNextTime) setGestureClaimReminderHidden(true)
        claim(row, riskAccepted = true, gesture = gesture)
    }

    private fun claim(message: ChatRoomMessage, riskAccepted: Boolean, gesture: Int? = null) {
        val id = message.oId
        val packet = message.redPacket ?: return
        clearJump(id)
        closeDetail()
        mutable.update { it.copy(claimingId = id) }
        val body = roomBody("id" to id, "type" to packet.type, "gesture" to gesture, "riskAccepted" to riskAccepted.takeIf { it })
        writes.start("领取红包", RoomMessagesNative::claimPacket, body) { receipt ->
            mutable.update { it.copy(claimingId = null) }
            val status = receipt?.let { claimText(it) }.orEmpty()
            if (receipt != null) {
                markDetailOnly(id)
                info(status)
            }
            if (state.value.redPacketResultSource?.oId.let { it == null || it == id }) openDetail(message, status)
        }
    }

    private fun claimText(r: JSONObject): String {
        val amount = r.getLong("amount")
        return if (amount < 0) "已扣除 ${-amount} 积分" else "抢到了 $amount 积分"
    }

    fun closeDetail() {
        reading?.cancel()
        mutable.update { it.copy(redPacketResult = null, redPacketResultSource = null, detailLoading = false, detailError = null) }
    }

    fun retryDetail() {
        val current = state.value
        if (current.detailError == null) return
        openDetail(current.redPacketResultSource ?: return, current.redPacketResult?.claimStatus.orEmpty())
    }

    private fun openDetail(message: ChatRoomMessage, status: String = "") {
        val packet = message.redPacket ?: return
        val id = message.oId
        reading?.cancel()
        val preview = RedPacketOpenResult(
            message = packet.message, count = packet.count, got = packet.got, who = emptyList(),
            senderId = message.authorId, packetType = packet.type, claimStatus = status,
        )
        mutable.update { it.copy(redPacketResultSource = message, redPacketResult = preview, detailLoading = true, detailError = null) }
        reading = scope.launch {
            try {
                val d = RoomMessagesNative::packetDetail.read(handle, roomBody("id" to id))
                check(d.getString("id") == id) { "红包详情编号不匹配" }
                check(d.getString("type") == packet.type) { "红包类型已变更，请刷新消息后重试" }
                val mine = d.optJSONObject("mine")
                val recipients = d.optJSONArray("recipientIds")
                val notRecipient = packet.type == RedPacketTypeSpecify && recipients != null && recipients.length() > 0 &&
                    (0 until recipients.length()).none { recipients.getString(it) == userId }
                val result = preview.copy(
                    message = d.getString("message"), count = d.getLong("count"), got = d.getLong("got"),
                    senderGesture = d.takeUnless { it.isNull("senderGesture") }?.getInt("senderGesture"),
                    who = d.getJSONArray("who").toRedPacketGotList(),
                    senderName = d.getString("senderName"), senderAvatar = d.getString("senderAvatar"),
                    senderNickname = d.optString("senderNickname"), senderId = d.optString("senderId"),
                    claimStatus = when {
                        mine != null -> claimText(mine)
                        status.isNotEmpty() -> status
                        d.getBoolean("historical") -> "已结束"
                        notRecipient -> "这是发给其他人的专属红包"
                        else -> ""
                    },
                )
                if (mine != null || notRecipient || d.getBoolean("historical") || result.got >= result.count ||
                    result.who.any { it.userId.isNotBlank() && it.userId == userId }) markDetailOnly(id)
                mutable.update { it.copy(redPacketResult = result, detailLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                mutable.update { it.copy(detailLoading = false, detailError = e.roomReason()) }
            }
        }
    }
}
