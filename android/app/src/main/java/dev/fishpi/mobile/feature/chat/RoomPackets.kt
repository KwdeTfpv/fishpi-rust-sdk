package dev.fishpi.mobile.feature.chat

import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.feature.redpacket.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

internal val supportedPackets = setOf(RedPacketTypeRandom, RedPacketTypeAverage, RedPacketTypeSpecify, RedPacketTypeHeartbeat, RedPacketTypeRockPaperScissors)
internal class RoomPackets(private val handle: Long, private val userId: String, private val scope: CoroutineScope, private val state: MutableStateFlow<ChatLegacyInteractionState>, private val writes: RoomWrites, private val riskHidden: () -> Boolean, private val hideRisk: () -> Unit, private val error: (String) -> Unit, private val info: (String) -> Unit, private val reconcile: (String) -> Unit) {
    private var reading: Job? = null
    private var viewing: JSONObject? = null
    private var target: ChatRoomMessage? = null
    fun closeDetail() { reading?.cancel(); viewing = null; target = null; state.update { it.copy(redPacketResult = null, redPacketResultSource = null) } }
    fun loadTypes() { scope.launch {
        state.update { it.copy(packetTypes = emptyMap(), packetCatalogStatus = "正在读取红包类型…") }
        try {
            val c = RoomMessagesNative::packetTypes.read(handle)
            val types = c.getJSONArray("list").mapObjects { it.getString("id") to it.getString("name") }.filter { it.first in supportedPackets }.toMap()
            state.update { it.copy(packetTypes = if (c.getBoolean("create")) types else emptyMap(), redPacketType = it.redPacketType.takeIf(types::containsKey) ?: types.keys.firstOrNull().orEmpty(), packetCatalogStatus = if (!c.getBoolean("create") || types.isEmpty()) "当前不支持创建红包" else "") }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { state.update { it.copy(packetCatalogStatus = e.roomReason()) } }
    } }
    fun click(message: ChatRoomMessage) {
        val packet = message.redPacket ?: return
        val claimable = packet.openable && !packet.finished && !packet.needGesture
        if (packet.type == RedPacketTypeHeartbeat && claimable && !riskHidden()) {
            state.update { it.copy(packetRiskPrompt = message) }
            return
        }
        detail(message, autoClaim = claimable)
    }

    fun confirmHeartbeatRisk(hideWarning: Boolean) {
        val message = state.value.packetRiskPrompt ?: return
        if (hideWarning) hideRisk()
        state.update { it.copy(packetRiskPrompt = null) }
        detail(message, autoClaim = true)
    }

    fun cancelHeartbeatRisk() {
        state.update { it.copy(packetRiskPrompt = null) }
    }

    fun detail(message: ChatRoomMessage, claimReceipt: JSONObject? = null, autoClaim: Boolean = false) {
        if (target === message) reading?.cancel() else closeDetail()
        target = message
        reading = scope.launch {
            try {
                val id = message.redPacket?.oId?.ifBlank { message.oId } ?: message.oId
                val d = RoomMessagesNative::packetDetail.read(handle,roomBody("id" to id)); check(d.getString("id") == id) { "红包详情编号不匹配" }
                val historical = d.getBoolean("historical"); val kind = d.getString("type")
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
                state.update { it.copy(redPacketResultSource = message,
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
                if (autoClaim && claimable) claim()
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
    private fun claimText(r: JSONObject) = "抢到了 ${r.getLong("amount")} 积分"
    fun claimGesture(message: ChatRoomMessage, gesture: Int) {
        val packet = message.redPacket ?: return
        val id = packet.oId.ifBlank { message.oId }
        if (id.isBlank() || !packet.openable || packet.finished || packet.type != RedPacketTypeRockPaperScissors) return
        if (message.authorId.isNotBlank() && message.authorId == userId) return
        if (gesture !in 0..2) return
        if (writes.busy) { error("请先处理未决操作"); return }
        writes.start("领取红包",RoomMessagesNative::claimPacket,roomBody("id" to id,"type" to packet.type,"gesture" to gesture,"riskAccepted" to true)) { r ->
            if (r != null) info(claimText(r)); detail(message,r)
        }
    }
    fun send(accepted: Boolean) {
        val s = state.value; val kind = s.redPacketType
        if (s.isSendingRedPacket || kind !in s.packetTypes || writes.busy) return
        if (kind in setOf(RedPacketTypeHeartbeat,RedPacketTypeRockPaperScissors) && !accepted) { error("请先确认积分损失风险"); return }
        val form = s.toRedPacketFormState()
        if (kind == RedPacketTypeSpecify && userId in form.recipientIds()) { error("专属红包只能指定其他用户"); return }
        val v = RedPacketFormValidator.validate(form)
        if (!v.isValid) { state.update { it.copy(redPacketMoneyError = v.moneyError, redPacketCountError = v.countError, redPacketReceiversError = v.receiversError) }; error(v.firstError ?: "红包表单有误"); return }
        state.update { it.copy(isSendingRedPacket = true, redPacketComposerOpen = false) }
        writes.start("发放红包",RoomMessagesNative::createPacket,roomBody("type" to kind,"message" to form.message,"money" to v.money,"count" to v.count,"gesture" to form.gesture,"recipientIds" to JSONArray(form.recipientIds()),"riskAccepted" to accepted)) { r ->
            state.update {
                if (r != null) it.copy(isSendingRedPacket = false, redPacketComposerOpen = false, redPacketReceivers = "", redPacketReceiversError = null)
                else it.copy(isSendingRedPacket = false, redPacketComposerOpen = true)
            }; if (r != null) { info("红包发送成功"); reconcile(r.getString("id")) }
        }
    }
}
