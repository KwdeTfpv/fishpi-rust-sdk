package dev.fishpi.mobile.feature.chat

import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.feature.redpacket.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
) {
    private val mutable = MutableStateFlow(
        RoomPacketState(gestureClaimReminderHidden = store.gestureClaimReminderHidden(userId)),
    )
    val state = mutable.asStateFlow()
    val composer = RoomPacketComposer(handle, userId, scope, mutable, writes, store, appearance, error, info, reconcile)
    private var reading: Job? = null
    private var viewing: JSONObject? = null
    private var target: ChatRoomMessage? = null
    fun closeDetail() { reading?.cancel(); viewing = null; target = null; mutable.update { it.copy(redPacketResult = null, redPacketResultSource = null) } }

    fun click(message: ChatRoomMessage) {
        val packet = message.redPacket ?: return
        val claimable = packet.openable && !packet.finished && !packet.needGesture
        if (packet.type == RedPacketTypeHeartbeat && claimable && !store.heartbeatRiskHidden(userId)) {
            mutable.update { it.copy(packetRiskPrompt = message) }
            return
        }
        detail(message, autoClaim = claimable)
    }

    fun confirmHeartbeatRisk(hideWarning: Boolean) {
        val message = state.value.packetRiskPrompt ?: return
        if (hideWarning) store.hideHeartbeatRisk(userId)
        mutable.update { it.copy(packetRiskPrompt = null) }
        detail(message, autoClaim = true)
    }

    fun cancelHeartbeatRisk() {
        mutable.update { it.copy(packetRiskPrompt = null) }
    }

    fun detail(message: ChatRoomMessage, claimReceipt: JSONObject? = null, autoClaim: Boolean = false) {
        if (target === message) reading?.cancel() else closeDetail()
        target = message
        reading = scope.launch {
            try {
                val id = message.redPacket?.oId?.ifBlank { message.oId } ?: message.oId
                val d = RoomMessagesNative::packetDetail.read(handle,roomBody("id" to id)); check(d.getString("id") == id) { "红包详情编号不匹配" }
                val historical = d.getBoolean("historical"); val kind = d.getString("type")
                check(kind == message.redPacket?.type) { "红包类型已变更，请刷新消息后重试" }
                val mine = d.optJSONObject("mine") ?: claimReceipt
                val isSender = d.optString("senderId") == userId && userId.isNotBlank()
                val receivers = d.optJSONArray("recipientIds")
                val addressedToMe = kind != "specify" || receivers == null || receivers.length() == 0 || (0 until receivers.length()).any { receivers.getString(it) == userId }
                val selfBlocked = isSender && kind == RedPacketTypeRockPaperScissors
                val eligible = !historical && !selfBlocked && kind in supportedPackets && mine == null && d.getLong("got") < d.getLong("count") && addressedToMe
                var catalogError: String? = null
                val claimable = eligible && try {
                    val c = RoomMessagesNative::packetTypes.read(handle); c.getBoolean("claim") && c.getJSONArray("list").mapObjects { it.getString("id") }.contains(kind)
                } catch (e: CancellationException) { throw e } catch (e: Exception) { catalogError = e.roomReason(); false }
                val status = when {
                    mine != null -> claimText(mine)
                    historical -> "已结束"
                    selfBlocked -> "不可领取"
                    catalogError != null -> "暂不可领取"
                    claimable -> "可领取"
                    else -> "不可领取"
                }
                viewing = d
                mutable.update { it.copy(redPacketResultSource = message,
                    redPacketResult = RedPacketOpenResult(
                        message = d.getString("message"),
                        count = d.getLong("count"),
                        got = d.getLong("got"),
                        senderGesture = d.takeUnless { it.isNull("senderGesture") }?.getInt("senderGesture"),
                        who = d.getJSONArray("who").toRedPacketGotList(),
                        senderName = d.getString("senderName"),
                        senderAvatar = d.getString("senderAvatar"),
                        claimStatus = status,
                        senderNickname = d.optString("senderNickname"),
                        packetType = kind,
                        senderId = d.optString("senderId"),
                    )) }
                if (autoClaim && claimable && kind != RedPacketTypeRockPaperScissors) claim()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { error(e.roomReason()) }
        }
    }
    private fun claim() {
        val d = viewing ?: return; val source = target ?: return
        val kind = d.getString("type")
        if (writes.busy) { error("请先处理未决操作"); return }
        writes.start("领取红包",RoomMessagesNative::claimPacket,roomBody("id" to d.getString("id"),"type" to kind,"riskAccepted" to (kind == RedPacketTypeHeartbeat))) { r ->
            if (r != null) info(claimText(r)); detail(source,r)
        }
    }
    private fun claimText(r: JSONObject): String {
        val amount = r.getLong("amount")
        return if (amount < 0) "已扣除 ${-amount} 积分" else "抢到了 $amount 积分"
    }

    fun restoreGestureClaimReminder() = setGestureClaimReminderHidden(false)

    private fun setGestureClaimReminderHidden(hidden: Boolean) {
        if (userId.isBlank()) return
        store.setGestureClaimReminderHidden(userId, hidden)
        mutable.update { it.copy(gestureClaimReminderHidden = hidden) }
    }

    fun claimGesture(message: ChatRoomMessage, gesture: Int, acceptLoss: Boolean, hideNextTime: Boolean) {
        val accepted = acceptLoss || state.value.gestureClaimReminderHidden
        if (!accepted) { error("请重新出拳并确认积分损失风险"); return }
        val packet = message.redPacket ?: return
        val id = packet.oId.ifBlank { message.oId }
        if (id.isBlank() || !packet.openable || packet.finished || packet.type != RedPacketTypeRockPaperScissors) return
        if (message.authorId.isNotBlank() && message.authorId == userId) { error("不能领取自己发出的猜拳红包"); return }
        if (gesture !in 0..2) return
        if (writes.busy) { error("请先处理未决操作"); return }
        if (acceptLoss && hideNextTime) setGestureClaimReminderHidden(true)
        writes.start("领取红包",RoomMessagesNative::claimPacket,roomBody("id" to id,"type" to packet.type,"gesture" to gesture,"riskAccepted" to accepted)) { r ->
            if (r != null) info(claimText(r)); detail(message,r)
        }
    }
}
