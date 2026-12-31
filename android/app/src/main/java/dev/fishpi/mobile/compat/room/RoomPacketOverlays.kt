package dev.fishpi.mobile.compat.room

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import dev.fishpi.mobile.FishPiOverlayWindow
import dev.fishpi.mobile.LocalAppSession
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.feature.chat.ChatAction
import dev.fishpi.mobile.feature.chat.RoomPacketState
import dev.fishpi.mobile.feature.redpacket.RedPacketAction
import dev.fishpi.mobile.feature.redpacket.toRedPacketResultUiModel
import dev.fishpi.mobile.ui.components.FishPiFullScreenDialog
import dev.fishpi.mobile.ui.kit.KitCheckRow
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitSpacing

@Composable
internal fun RoomPacketOverlays(
    state: RoomPacketState,
    messages: List<ChatRoomMessage>,
    gestureClaim: Pair<ChatRoomMessage, Int>?,
    clearClaim: () -> Unit,
    dispatch: (ChatAction) -> Unit,
) {
    val session = LocalAppSession.current
    if (state.composerOpen) {
        key(session.handle) {
            FishPiFullScreenDialog(onDismissRequest = { dispatch(ChatAction.PacketForm(RedPacketAction.Dismiss)) }) {
                FishPiOverlayWindow {
                    RoomPacketForm(state) { dispatch(ChatAction.PacketForm(it)) }
                }
            }
        }
    }
    val redPacketResultSource = state.redPacketResultSource
    state.redPacketResult?.let { result ->
        FishPiFullScreenDialog(onDismissRequest = { dispatch(ChatAction.ClearRedPacketResult) }) {
            FishPiOverlayWindow {
                RoomPacketReceipt(
                    state = result.toRedPacketResultUiModel(
                        senderName = redPacketResultSource?.userName.orEmpty(),
                        senderAvatar = redPacketResultSource?.userAvatarURL.orEmpty(),
                        packetMessage = redPacketResultSource?.redPacket?.message.orEmpty(),
                        selfUsername = session.user.userName,
                        selfUserId = session.user.userId,
                        finished = redPacketResultSource?.redPacket?.finished == true || result.count > 0L && result.got >= result.count,
                        senderNickname = redPacketResultSource?.userNickname.orEmpty(),
                    ),
                    claimStatus = result.claimStatus,
                    loading = state.detailLoading,
                    detailError = state.detailError,
                    onRetry = { dispatch(ChatAction.RetryRedPacketDetail) },
                    onBack = { dispatch(ChatAction.ClearRedPacketResult) },
                )
            }
        }
    }

    val latestClaim by rememberUpdatedState(gestureClaim)
    gestureClaim?.let { (message, gesture) ->
        val packet = message.redPacket
        val current = messages.firstOrNull { it.oId == message.oId }
        val own = message.authorId.isNotBlank() && message.authorId == session.user.userId
        val available = !own && packet != null && current != null && current.redPacket == packet && !current.unavailable && packet.openable && !packet.finished
        var accepted by remember(session.handle, message, gesture) { mutableStateOf(false) }
        var hideNextTime by remember(session.handle, message, gesture) { mutableStateOf(false) }
        KitDialog(
            title = "确认猜拳领取？",
            onDismissRequest = { clearClaim() },
            confirmLabel = "确认出拳",
            confirmEnabled = available && accepted,
            onConfirm = {
                if (available && accepted && latestClaim == (message to gesture)) {
                    clearClaim()
                    dispatch(ChatAction.ConfirmGestureClaim(message, gesture, accepted, hideNextTime))
                }
            },
        ) {
            if (own) Text("不能领取自己发出的猜拳红包。")
            else if (!available) Text("红包状态已变更，请重新选择。") else {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                ) {
                    Text("${message.displayName} 的 ${packet.money} 积分红包（编号 ${packet.oId.ifBlank { message.oId }}）")
                    Text("你将出${listOf("石头", "剪刀", "布").getOrNull(gesture)}。出拳后无法更改，输掉可能扣除你的积分。")
                    KitCheckRow(checked = accepted, onCheckedChange = { accepted = it }, label = "我接受积分损失风险")
                    if (session.user.userId.isNotBlank()) {
                        KitCheckRow(
                            checked = hideNextTime,
                            onCheckedChange = { hideNextTime = it },
                            label = "不再提醒",
                        )
                    }
                }
            }
        }
    }

    if (state.packetRiskPrompt != null) {
        RoomPacketRiskPrompt(
            onConfirm = { hide -> dispatch(ChatAction.ConfirmHeartbeatRisk(hide)) },
            onDismiss = { dispatch(ChatAction.CancelHeartbeatRisk) },
        )
    }
}
