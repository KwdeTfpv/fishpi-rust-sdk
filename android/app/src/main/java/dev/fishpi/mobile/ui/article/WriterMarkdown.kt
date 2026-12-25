package dev.fishpi.mobile.ui.article

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import dev.fishpi.mobile.domain.article.ArticleMedia
import dev.fishpi.mobile.domain.article.ArticleWriter
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.media.rememberChatAttachmentPicker

internal class WriterEditor(val writer: ArticleWriter, val media: ArticleMedia) {
    val body = media === writer.body
    val label = if (body) "正文" else "打赏内容"
    val focus = FocusRequester()
    var focused by mutableStateOf(false)
    var value by mutableStateOf(TextFieldValue(media.text, TextRange(media.text.length)))
        private set
    val count by derivedStateOf { media.text.codePointCount(0, media.text.length) }

    fun change(next: TextFieldValue) {
        if (writer.locked) return
        if (next.text != media.text) {
            media.edit(next.text)
            writer.clearIssue()
        }
        value = next
    }

    fun insert(uri: Uri, video: Boolean) {
        check(!writer.locked) { "当前草稿不可编辑，请稍后重试" }
        val position = media.add(uri, video, value.selection.end)
        value = TextFieldValue(media.text, TextRange(position))
        writer.clearIssue()
    }

    fun remove(index: Int) {
        if (writer.locked) return
        val item = media.attachments.items.firstOrNull { it.index == index } ?: return
        fun move(position: Int) = if (!item.referenced || position <= item.offset) position
            else (position - item.token.length).coerceAtLeast(item.offset)
        val selection = value.selection
        media.remove(index)
        value = TextFieldValue(media.text, TextRange(move(selection.start), move(selection.end)))
        writer.clearIssue()
    }

    fun format(prefix: String, suffix: String, sample: String) {
        if (writer.locked) return
        val range = value.selection
        val start = range.min
        val end = range.max
        if (media.attachments.items.any { item ->
                item.referenced && (start in item.offset + 1 until item.offset + item.token.length ||
                    end in item.offset + 1 until item.offset + item.token.length)
            }) {
            writer.error = "请将光标移到附件标记外，或选中完整标记"
            return
        }
        val middle = if (range.collapsed) sample else ""
        val from = start + prefix.length
        val to = from + middle.length + end - start
        if (suffix.isNotEmpty()) media.edit(value.text.replaceRange(end, end, suffix))
        val next = media.text.replaceRange(start, start, prefix + middle)
        change(TextFieldValue(next, TextRange(from, to)))
        focus.requestFocus()
    }
}

@Composable
internal fun rememberWriterGallery(editor: WriterEditor): () -> Unit {
    val picker = rememberChatAttachmentPicker(
        onPicked = editor::insert,
        onError = { editor.writer.error = it },
        draftKey = "writer:${editor.writer.instance}:${editor.label}",
    )
    return picker::openGallery
}

@Composable
internal fun MarkdownTools(editor: WriterEditor, gallery: () -> Unit, preview: (WriterEditor) -> Unit, fullscreen: Boolean = false) {
    val enabled = !editor.writer.locked
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
            KitIconAction(KitIcons.Image, "插入图片或视频", gallery, enabled = enabled)
            KitIconAction(KitIcons.TextBold, "粗体", { editor.format("**", "**", "粗体") }, enabled = enabled)
            KitIconAction(KitIcons.TextItalic, "斜体", { editor.format("*", "*", "斜体") }, enabled = enabled)
            KitIconAction(KitIcons.TextHeading, "标题", { editor.format("\n## ", "\n", "小标题") }, enabled = enabled)
            KitIconAction(KitIcons.ListBullets, "列表", { editor.format("\n- ", "\n", "列表项") }, enabled = enabled)
            KitIconAction(KitIcons.Link, "链接", { editor.format("[", "](https://)", "链接文字") }, enabled = enabled)
            KitIconAction(KitIcons.FormatQuote, "引用", { editor.format("\n> ", "\n", "引用内容") }, enabled = enabled)
        }
        if (!fullscreen) KitIconAction(KitIcons.Eye, "预览${editor.label}", { preview(editor) }, tint = Kit.colors.link)
    }
}

@Composable
internal fun MarkdownField(editor: WriterEditor, fullscreen: Boolean, modifier: Modifier = Modifier) {
    val writer = editor.writer
    KitTextField(
        value = editor.value,
        onValueChange = editor::change,
        modifier = modifier.focusRequester(editor.focus).onFocusChanged { editor.focused = it.isFocused }
            .semantics { contentDescription = editor.label },
        enabled = !writer.locked,
        placeholder = if (editor.body) "分享你此刻的想法…" else "填写打赏后可见的内容…",
        singleLine = false,
        minLines = when { fullscreen -> 48; editor.body -> 16; else -> 3 },
        maxLines = when { fullscreen -> Int.MAX_VALUE; editor.body -> 40; else -> 16 },
        isError = writer.invalid == editor.label,
    )
}

@Composable
internal fun WriterAttachments(editor: WriterEditor) {
    if (editor.media.attachments.items.isEmpty()) return
    val target = if (editor.body) "正文附件" else "打赏附件"
    Box(Modifier.writerTarget(editor.writer, target)) {
        ArticleAttachments(editor.media, { !editor.writer.locked }, editor::remove, editor.writer::clearIssue)
    }
}

@Composable
internal fun WriterCount(editor: WriterEditor) {
    Text("${editor.count} 字", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, maxLines = 1)
}
