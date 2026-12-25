package dev.fishpi.mobile.feature.chat

import dev.fishpi.mobile.data.ChatRoomMessage

sealed interface ChatAction {
    data object Reconnect : ChatAction
    data object LoadChatAppearance : ChatAction
    data class SelectChatBubble(val bubbleId: String) : ChatAction
    data class SelectChatFrame(val frameId: String) : ChatAction
    data object SaveChatAppearance : ChatAction
    data object RetryChatAppearance : ChatAction
    data object LoadAppearanceShop : ChatAction
    data class ConfirmAppearancePurchase(val quote: dev.fishpi.mobile.domain.appearance.AppearanceQuote) : ChatAction
    data object RetryAppearancePurchase : ChatAction
    data object DismissAppearancePurchase : ChatAction
    data object JumpToBottom : ChatAction
    data class FollowBottomChanged(val value: Boolean) : ChatAction
    data class NewMessagesRemainingChanged(val remaining: Int) : ChatAction

    data class ChangeInput(val value: String) : ChatAction
    data class ChangeCursor(val position: Int) : ChatAction
    data class SendText(val content: String, val attempt: Long, val finished: (Long, Boolean) -> Unit) : ChatAction
    data class ResolveWrite(val promptId: String, val proceed: Boolean) : ChatAction
    data class SetTopic(val topic: String) : ChatAction
    data class PickAttachment(val uri: android.net.Uri, val isVideo: Boolean) : ChatAction
    data class RemoveAttachment(val index: Int) : ChatAction
    data class RetryAttachment(val index: Int) : ChatAction

    data class RevokeMessage(val message: ChatRoomMessage) : ChatAction
    data class ReactToMessage(val message: ChatRoomMessage, val reaction: String) : ChatAction
    data class RepeatMessage(val message: ChatRoomMessage) : ChatAction

    data object ToggleEmoji : ChatAction
    data object OpenEmojiPanel : ChatAction
    data object CloseEmojiPanel : ChatAction
    data class SelectEmojiGroup(val groupId: String) : ChatAction
    data class PickEmoji(val name: String, val url: String) : ChatAction
    data object SearchMention : ChatAction
    data class PickMention(val username: String) : ChatAction

    data object OpenBarragerComposer : ChatAction
    data object DismissBarragerComposer : ChatAction
    data class ChangeBarragerContent(val value: String) : ChatAction
    data object SendBarrager : ChatAction
    data class ClearBarrager(val id: String) : ChatAction

    data object OpenRedPacketComposer : ChatAction
    data object DismissRedPacketComposer : ChatAction
    data class ChangeRedPacketType(val value: String) : ChatAction
    data class ChangeRedPacketMoney(val value: String) : ChatAction
    data class ChangeRedPacketCount(val value: String) : ChatAction
    data class ChangeRedPacketMessage(val value: String) : ChatAction
    data class ChangeRedPacketReceivers(val value: String) : ChatAction
    data class ChangeRedPacketGesture(val value: Int) : ChatAction
    data class SendRedPacket(val form: dev.fishpi.mobile.feature.redpacket.RedPacketFormState, val acceptLoss: Boolean) : ChatAction
    data object RetryPacketCatalog : ChatAction
    data class ClickRedPacket(val message: ChatRoomMessage) : ChatAction
    data class ConfirmGestureClaim(val message: ChatRoomMessage, val gesture: Int, val acceptLoss: Boolean) : ChatAction
    data class ConfirmHeartbeatRisk(val hideWarning: Boolean) : ChatAction
    data object CancelHeartbeatRisk : ChatAction
    data object ClearRedPacketResult : ChatAction
    data object ClearRedPacketJumpTarget : ChatAction
}
