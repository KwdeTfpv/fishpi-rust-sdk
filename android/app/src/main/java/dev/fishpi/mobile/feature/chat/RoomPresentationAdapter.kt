package dev.fishpi.mobile.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import dev.fishpi.mobile.shared.message.ChatQuote
import dev.fishpi.mobile.shared.message.blocksChatMessage
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.data.ChatFilterConfig
import dev.fishpi.mobile.data.ChatOnlineUser
import dev.fishpi.mobile.data.EmojiGroupView
import dev.fishpi.mobile.data.EmojiItemView
import dev.fishpi.mobile.data.ComposerAttachment
import dev.fishpi.mobile.data.AtUserCandidate
import dev.fishpi.mobile.plugin.PluginToolbarEntry
import dev.fishpi.mobile.plugin.PluginMenuAction

internal interface DefaultChatUiBridge {
    val input: String
    val messages: List<ChatRoomMessage>
    val renderModel: dev.fishpi.mobile.feature.chat.render.ChatRenderModel
    val isLoading: Boolean
    val isLoadingMore: Boolean
    val hasMoreHistory: Boolean
    val historyLoaded: Boolean
    val contextWindow: Boolean
    val windowRevision: Long
    val hasLaterHistory: Boolean
    val loadingLater: Boolean
    val isSending: Boolean
    val chatTopic: String
    val chatOnlineCount: Int
    val chatOnlineUsers: List<ChatOnlineUser>
    val error: String?
    val unreadNewMessages: Int
    val redPacketJumpTargetId: String?
    val location: RoomLocation?
    val previewLinkUrl: String?
    val actionMessage: ChatRoomMessage?
    val actionMessageRevoked: Boolean
    val quote: ChatQuote?
    val focusInputAfterQuote: Boolean
    val inputResetKey: Int
    val emojiPanelOpen: Boolean
    val emojiGroups: List<EmojiGroupView>
    val emojiItems: List<EmojiItemView>
    val selectedEmojiGroupId: String
    val isLoadingEmojiPack: Boolean
    val emojiPackError: String?
    val favoriteEmojiUrl: String?
    val isFavoritingEmoji: Boolean
    val attachmentPanelOpen: Boolean
    val packets: RoomPacketState
    val atCandidates: List<AtUserCandidate>
    val mentionQuery: String?
    val mentionLoading: Boolean
    val mentionError: String?
    val attachments: List<ComposerAttachment>
    val composerCursorRequest: Int?
    val blockedMessagesOpen: Boolean
    val scrollToBottomRequest: Int
    val scrollToBottomMinItems: Int
    val automaticScroll: Boolean
    val pluginToolbarEntries: List<PluginToolbarEntry>
    val pluginMenuActions: List<PluginMenuAction>

    fun setPluginScene(scene: String)
    fun releasePluginScene()
    fun setPluginSystemMessageHandler(shouldFollowBottom: () -> Boolean)
    fun clearError()
    fun showError(reason: String)
    fun closeAttachmentPanel()
    fun refreshHistory()
    fun loadMoreHistory(later: Boolean, done: (HistoryResult) -> Unit)
    fun requestJumpToLatest()
    fun cancelLocation(request: Int)
    fun onLocateMessageHandled(request: Int): Boolean
    fun showBlockedMessages()
    fun onNearBottomChanged(nearBottom: Boolean)
    fun showLinkPreview(url: String)
    fun replaceDraft(value: String, requestFocus: Boolean = false, resetInput: Boolean = false)
    fun setQuote(quote: ChatQuote?)
    fun clearCursorRequest()
    fun clearFocusInputRequest()
    fun openAttachmentPanel()
    fun openPluginManager()
    fun openEmojiManager()
    fun favoriteEmoji(url: String)
    fun confirmFavoriteEmoji(groupId: String, name: String)
    fun dismissFavoriteEmoji()
    fun emitPluginToolbarAction(entry: PluginToolbarEntry, actionId: String)
    fun emitPluginMenuAction(action: PluginMenuAction, message: ChatRoomMessage)
    fun dismissLinkPreview()
    fun dismissMessageActions()
    fun dismissBlockedMessages()
    fun showMessageActions(message: ChatRoomMessage, revoked: Boolean)
}

@Composable
internal fun ChatRealtimeRouteLifecycle(
    chatController: ChatController,
    enabled: Boolean,
    chatFilters: ChatFilterConfig,
    isRoomVisible: () -> Boolean,
    shouldFollowBottom: () -> Boolean,
) {
    val latestChatFilters by rememberUpdatedState(chatFilters)
    val latestRoomVisible by rememberUpdatedState(isRoomVisible)
    val latestShouldFollowBottom by rememberUpdatedState(shouldFollowBottom)

    DisposableEffect(chatController, enabled) {
        if (enabled) {
            chatController.connectRealtime(
                shouldBlockMessage = { incoming -> latestChatFilters.blocksChatMessage(incoming) },
                isRoomVisible = { latestRoomVisible() },
                shouldFollowBottom = { latestShouldFollowBottom() },
            )
        } else {
            chatController.disconnectRealtime(markPaused = false)
        }
        onDispose {
            chatController.disconnectRealtime(markPaused = false)
        }
    }
}
