package dev.fishpi.mobile.feature.chat

import dev.fishpi.mobile.data.ChatOnlineUser
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.data.RedPacketOpenResult
import dev.fishpi.mobile.feature.redpacket.*

internal data class ReceiverSearch(
    val query: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val matches: List<ChatOnlineUser> = emptyList(),
)

internal data class RoomPacketState(
    val composerOpen: Boolean = false,
    val types: Map<String, String> = emptyMap(),
    val catalogStatus: String = "",
    val catalogLoading: Boolean = false,
    val form: RedPacketFormState = RedPacketFormState(count = "5"),
    val counts: Map<String, String> = emptyMap(),
    val search: ReceiverSearch = ReceiverSearch(),
    val recipients: Map<String, ChatOnlineUser> = emptyMap(),
    val gestureClaimReminderHidden: Boolean = false,
    val packetRiskPrompt: ChatRoomMessage? = null,
    val claimingId: String? = null,
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    val redPacketResult: RedPacketOpenResult? = null,
    val redPacketResultSource: ChatRoomMessage? = null,
) {
    fun withPacketType(type: String): RoomPacketState {
        if (type == form.type) return this
        val gesture = type == RedPacketTypeRockPaperScissors
        return copy(
            search = ReceiverSearch(),
            counts = counts + (form.type to form.count),
            form = form.copy(
                type = type,
                count = counts[type] ?: if (gesture) "1" else "5",
                money = if (gesture && (form.money.toIntOrNull() ?: 0) < 256) "256" else form.money,
                message = if (form.message == defaultRedPacketMessage(form.type)) defaultRedPacketMessage(type) else form.message,
                moneyError = null,
                countError = null,
                receiversError = null,
            ),
        )
    }
}
