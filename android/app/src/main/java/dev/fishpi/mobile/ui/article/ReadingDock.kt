package dev.fishpi.mobile.ui.article

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.domain.article.ReadingArticle
import dev.fishpi.mobile.domain.article.ArticleInteraction
import dev.fishpi.mobile.domain.article.ArticleMedia
import dev.fishpi.mobile.domain.article.ArticleReader
import dev.fishpi.mobile.ui.back.BackLayer
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.compat.content.DraftAttachments

@Composable
internal fun ArticleAttachments(
    media: ArticleMedia,
    enabled: () -> Boolean,
    onRemove: (Int) -> Unit = media::remove,
    onRetried: () -> Unit = {},
) {
    val items = media.attachments.items
    if (items.isEmpty()) return
    DraftAttachments(items, onRetry = { index ->
        if (enabled()) items.firstOrNull { it.index == index }?.let {
            media.retry(it.uploadId)
            onRetried()
        }
    }, onRemove = { if (enabled()) onRemove(it) })
}

@Composable
private fun DockCount(icon: ImageVector, label: String, count: Long, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val color = if (selected) Kit.colors.link else Kit.colors.muted
    Box(Modifier.size(KitSpacing.touch).clickable(enabled = enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, label, Modifier.size(KitSpacing.xl - KitSpacing.xs), tint = color)
            Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReadingDock(reader: ArticleReader, detail: ReadingArticle, focus: FocusRequester, onGallery: () -> Unit, onCamera: () -> Unit, onThank: () -> Unit, onComments: () -> Unit, emojiTray: @Composable ((String) -> Unit) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val manager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    var emoji by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible) { if (!imeVisible && focused) manager.clearFocus() }
    val active = focused || emoji || reader.draft.text.isNotBlank() || reader.reply != null || !reader.draft.attachments.isEmpty
    val c = Kit.colors
    fun closeInput() { emoji = false; manager.clearFocus(); keyboard?.hide(); if (reader.draft.text.isBlank()) reader.reply = null }
    fun clearReply() { reader.reply = null; if (reader.draft.text.isBlank()) closeInput() }
    BackLayer("article-input-${reader.id}", reader.visible && (emoji || focused)) { closeInput() }
    LaunchedEffect(reader.sent) { if (reader.sent > 0) closeInput() }
    Column(Modifier.fillMaxWidth().background(c.surface)) {
        KitHairline()
        Column(Modifier.fillMaxWidth().padding(horizontal = KitSpacing.sm, vertical = KitSpacing.xs)) {
            ArticleAttachments(reader.draft, { !reader.busy })
            reader.reply?.let {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.accent.copy(alpha = 0.08f)).padding(start = KitSpacing.md, end = KitSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(KitIcons.ArrowBendUpLeft, null, Modifier.size(16.dp), tint = c.link)
                    Spacer(Modifier.width(KitSpacing.sm))
                    Text("回复 ${it.label()}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = c.link, maxLines = 1)
                    KitIconButton(KitIcons.Close, "取消回复", ::clearReply, Modifier.size(36.dp), enabled = !reader.busy, iconSize = 18.dp, tint = c.muted)
                }
            }
            val counts: @Composable () -> Unit = {
                Row {
                    DockCount(KitIcons.ThumbUp, "点赞", detail.goodCount, detail.voteState == 1, reader.canAct) { reader.act(ArticleInteraction.Like) }
                    DockCount(KitIcons.Favorite, "感谢", detail.thankCount, detail.thanked, reader.canAct && !detail.thanked && !reader.isAuthor(detail.uid), onThank)
                    DockCount(KitIcons.Bookmark, "收藏", detail.collectCount, detail.following, reader.canAct) { reader.act(ArticleInteraction.Collect) }
                    DockCount(KitIcons.ChatBubbleOutline, "写评论", detail.commentCount, false, true, onComments)
                }
            }
            BoxWithConstraints {
                val split = !active && maxWidth < KitSpacing.touch * 6 + KitSpacing.xl * 2
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).background(c.raised, MaterialTheme.shapes.large), verticalAlignment = Alignment.CenterVertically) {
                            KitIconButton(KitIcons.SentimentSatisfied, "表情", { emoji = !emoji; if (emoji) { keyboard?.hide(); manager.clearFocus() } }, enabled = reader.canWrite, tint = c.onRaised)
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (reader.draft.text.isEmpty()) Text(if (!reader.commentable) "评论已关闭" else if (reader.reply != null) "写回复" else "写评论", color = c.muted, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                                BasicTextField(reader.draft.text, reader.draft::edit, Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused; if (focused) emoji = false }.semantics { contentDescription = "评论输入" }, enabled = reader.canWrite, textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onRaised), cursorBrush = SolidColor(c.link), maxLines = 4)
                            }
                            Box(Modifier.size(KitSpacing.touch).clip(MaterialTheme.shapes.large).combinedClickable(enabled = reader.canWrite, role = Role.Button, onLongClickLabel = "拍照", onLongClick = onCamera, onClick = onGallery), contentAlignment = Alignment.Center) { Icon(KitIcons.Add, "选图片，长按拍照", tint = c.onRaised) }
                            if (active) KitIconButton(KitIcons.Send, "发送评论", reader::send, enabled = reader.canWrite && reader.draft.text.isNotBlank(), tint = if (reader.canWrite) c.link else c.muted)
                        }
                        if (!active && !split) counts()
                    }
                    if (split) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { counts() }
                }
            }
            if (emoji) emojiTray { text -> if (reader.canWrite) { reader.draft.edit(reader.draft.text + text); emoji = false; focus.requestFocus(); keyboard?.show() } }
        }
    }
}
