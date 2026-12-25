package dev.fishpi.mobile.compat.privatechat

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import dev.fishpi.mobile.domain.privatechat.PrivatePeer
import dev.fishpi.mobile.ui.components.ChatToolAction
import dev.fishpi.mobile.compat.content.AccountEmojiTray
import dev.fishpi.mobile.compat.content.DraftAttachments
import dev.fishpi.mobile.ui.media.rememberChatAttachmentPicker
import dev.fishpi.mobile.ui.room.composer.*

@Composable
internal fun PrivateDock(peer: PrivatePeer, sending: Boolean, tray: RoomTray, onTray: (RoomTray) -> Unit, panelHeight: Dp) {
    val model = peer.draft
    val draft by model.state.collectAsState()
    val picker = rememberChatAttachmentPicker(draftKey = "private:${peer.name}", onPicked = { uri, video -> model.attach(uri, video); onTray(RoomTray.None) }, onError = peer::errorMessage)
    val tools = listOf(
        ChatToolAction("gallery", "相册", KitIcons.Photo, onClick = picker::openGallery),
        ChatToolAction("camera", "拍照", KitIcons.CameraAlt, onClick = picker::openCamera),
        ChatToolAction("file", "文件", KitIcons.AttachFile, onClick = picker::openFile),
    )
    RoomComposer(draft.text, 0, draft.cursorRequest, draft.focus, true, sending,
        draft.quote != null || draft.attachments.hasSendableAttachment, tray, onTray, model::edit, model::cursor,
        model::cursorHandled, model::focusHandled, onSubmit = { text -> onTray(RoomTray.None); peer.submit(text) }, extras = {
            draft.quote?.let { DraftReference("引用 @${it.username}：${it.preview}", "取消引用") { model.quote(null) } }
            if (!draft.attachments.isEmpty) DraftAttachments(draft.attachments.items, model::retry, model::remove)
        }, panelHeight = panelHeight, panel = { height ->
            Box(Modifier.fillMaxWidth().height(height)) {
                when (tray) {
                    RoomTray.Tools -> RoomToolTray(tools, height)
                    RoomTray.Emoji -> AccountEmojiTray(peer.handle, height) { emoji -> model.insert("![${emoji.name.ifBlank { "表情" }}](${emoji.url})") }
                    RoomTray.None -> Unit
                }
            }
        })
}
