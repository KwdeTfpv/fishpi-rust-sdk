package dev.fishpi.mobile.compat.content

import dev.fishpi.mobile.shared.content.safeWebSource
import androidx.compose.runtime.*
import androidx.compose.ui.unit.Dp
import dev.fishpi.mobile.data.AttachmentUpload
import dev.fishpi.mobile.data.ComposerAttachment
import dev.fishpi.mobile.data.EmojiGroupView
import dev.fishpi.mobile.data.EmojiItemView
import dev.fishpi.mobile.ui.content.*
import dev.fishpi.mobile.ui.room.composer.DraftThumbnailStrip
import dev.fishpi.mobile.ui.room.composer.EmojiChoiceTray
import dev.fishpi.mobile.ui.overlay.LocalMediaOverlay

internal fun EmojiGroupView.choice() = EmojiGroupChoice(id, name, isDefault)
internal fun EmojiItemView.choice() = EmojiChoice(id, name, safeWebSource(url).orEmpty())

@Composable
internal fun RoomEmojiTray(groups: List<EmojiGroupView>, items: List<EmojiItemView>, selected: String,
    loading: Boolean, error: String?, onGroup: (String) -> Unit, onPick: (EmojiItemView) -> Unit,
    onRetry: () -> Unit, onManage: (() -> Unit)?, maxHeight: Dp) {
    EmojiChoiceTray(remember(groups) { groups.map { it.choice() } }, remember(items) { items.map { it.choice() }.filter { it.url.isNotEmpty() } }, selected,
        loading, error, onGroup, { picked -> items.firstOrNull { it.id == picked.id }?.let(onPick) }, onRetry, onManage, maxHeight)
}

@Composable
internal fun DraftAttachments(attachments: List<ComposerAttachment>, onRetry: (Int) -> Unit, onRemove: (Int) -> Unit) {
    val viewer = LocalMediaOverlay.current
    val sources = LocalContentSources.current
    val tiles = remember(attachments) { attachments.map { a ->
        DraftThumbnail(a.index, a.uploadId, a.previewUri.toString(), a.isVideo, when {
            a.status == AttachmentUpload.Status.Failed -> a.error ?: "上传失败"
            a.status == AttachmentUpload.Status.Uploading -> "上传中…"
            !a.referenced -> "未引用"
            else -> "已上传"
        }, a.status == AttachmentUpload.Status.Failed)
    } }
    DraftThumbnailStrip(tiles, { index -> attachments.firstOrNull { it.index == index }?.let { a ->
        val src = sources.allowPicked(a.previewUri); if (a.isVideo) viewer.openVideo(src) else viewer.open(src)
    } }, onRetry, onRemove)
}
