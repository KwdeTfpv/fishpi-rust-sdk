package dev.fishpi.mobile.compat.room.composer

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import dev.fishpi.mobile.feature.chat.ChatAction
import dev.fishpi.mobile.feature.chat.DefaultChatUiBridge
import dev.fishpi.mobile.ui.components.ChatToolAction
import dev.fishpi.mobile.ui.room.composer.*
import dev.fishpi.mobile.compat.content.DraftAttachments
import dev.fishpi.mobile.compat.content.RoomEmojiTray

@Composable
internal fun ChatComposerDock(
    bridge: DefaultChatUiBridge, dispatch: (ChatAction) -> Unit,
    topic: RoomTopicDraft, sendOnEnter: Boolean, toolActions: List<ChatToolAction>,
    cursorRequest: Int?, onCursor: (Int) -> Unit, cursorHandled: () -> Unit,
    panelHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val tray = when {
        bridge.emojiPanelOpen -> RoomTray.Emoji
        bridge.attachmentPanelOpen -> RoomTray.Tools
        else -> RoomTray.None
    }
    RoomComposer(input = bridge.input, resetKey = bridge.inputResetKey, cursorRequest = bridge.composerCursorRequest ?: cursorRequest,
        focusRequested = bridge.focusInputAfterQuote || topic.requestFocus, sendOnEnter = sendOnEnter, sending = bridge.isSending,
        hasExtrasToSend = topic.selected != null || bridge.attachments.any { it.referenced }, tray = tray,
        onTray = { next -> when (next) {
            RoomTray.None -> {
                if (bridge.emojiPanelOpen) dispatch(ChatAction.CloseEmojiPanel)
                if (bridge.attachmentPanelOpen) bridge.closeAttachmentPanel()
            }
            RoomTray.Tools -> bridge.openAttachmentPanel()
            RoomTray.Emoji -> { bridge.closeAttachmentPanel(); dispatch(ChatAction.OpenEmojiPanel) }
        } },
        onChange = { dispatch(ChatAction.ChangeInput(it)) }, onCursor = { onCursor(it); dispatch(ChatAction.ChangeCursor(it)) },
        onRequestHandled = { cursorHandled(); bridge.clearCursorRequest() }, onFocusHandled = { topic.focused(); bridge.clearFocusInputRequest() },
        onSubmit = {
            topic.send(it, bridge, dispatch)
            if (bridge.emojiPanelOpen) dispatch(ChatAction.CloseEmojiPanel)
            if (bridge.attachmentPanelOpen) bridge.closeAttachmentPanel()
        },
        extras = {
            topic.selected?.let { DraftReference("话题 · #$it#", "取消话题引用", topic::cancel) }
            bridge.quote?.let { DraftReference("回复 ${it.username}：${it.preview}", "取消消息回复") { bridge.setQuote(null) } }
            if (bridge.attachments.isNotEmpty()) DraftAttachments(bridge.attachments, { dispatch(ChatAction.RetryAttachment(it)) }, { dispatch(ChatAction.RemoveAttachment(it)) })
            MentionSuggestions(
                candidates = bridge.atCandidates,
                query = bridge.mentionQuery,
                loading = bridge.mentionLoading,
                error = bridge.mentionError,
                onPick = { dispatch(ChatAction.PickMention(it)) },
                onRetry = { dispatch(ChatAction.SearchMention(bridge.mentionAnchor, bridge.mentionQuery)) },
            )
        }, panel = { maxHeight ->
            Box(Modifier.fillMaxWidth().height(maxHeight)) {
                when (tray) {
                    RoomTray.Tools -> Column(Modifier.fillMaxSize()) {
                        RoomToolTray(toolActions, maxHeight)
                    }
                    RoomTray.Emoji -> RoomEmojiTray(bridge.emojiGroups, bridge.emojiItems, bridge.selectedEmojiGroupId, bridge.isLoadingEmojiPack, bridge.emojiPackError,
                        { dispatch(ChatAction.SelectEmojiGroup(it)) }, { dispatch(ChatAction.PickEmoji(it.name, it.url)) },
                        { if (bridge.selectedEmojiGroupId.isNotBlank()) dispatch(ChatAction.SelectEmojiGroup(bridge.selectedEmojiGroupId)) else { dispatch(ChatAction.CloseEmojiPanel); dispatch(ChatAction.OpenEmojiPanel) } }, bridge::openEmojiManager, maxHeight)
                    RoomTray.None -> Unit
                }
            }
        }, modifier = modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)),
        panelHeight = panelHeight,
    )
}
