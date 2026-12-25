package dev.fishpi.mobile.data

import android.net.Uri
import dev.fishpi.mobile.utils.DraftEdit
import dev.fishpi.mobile.utils.attachmentPlaceholder

data class ComposerAttachment(
    val index: Int,
    val uploadId: Long,
    val previewUri: Uri,
    val isVideo: Boolean,
    val status: AttachmentUpload.Status = AttachmentUpload.Status.Uploading,
    val uploaded: UploadedChatFile? = null,
    val error: String? = null,
    val offset: Int,
    val progress: Int = -2,
    val canRetry: Boolean = false,
) {
    val referenced: Boolean get() = offset >= 0
    val token: String get() = attachmentPlaceholder(index)
    val statusLabel: String get() = when {
        status == AttachmentUpload.Status.Failed -> error ?: "上传失败"
        status == AttachmentUpload.Status.Uploading -> when (progress) {
            -2 -> "准备附件…"
            -1 -> "获取票据…"
            100 -> "等待服务端确认…"
            else -> "上传 $progress%"
        }
        !referenced -> "未引用"
        else -> "已上传"
    }
}

data class ComposerAttachments(
    val items: List<ComposerAttachment> = emptyList(),
    private val source: String = "",
) {
    val isEmpty: Boolean get() = items.isEmpty()

    val hasPendingUpload: Boolean
        get() = items.any { it.referenced && it.status == AttachmentUpload.Status.Uploading }

    val hasSendableAttachment: Boolean
        get() = items.any { it.referenced && it.status != AttachmentUpload.Status.Failed }

    val pendingUploadIds: List<Long>
        get() = items.filter { it.referenced && it.status == AttachmentUpload.Status.Uploading }
            .map { it.uploadId }

    val allUploadIds: List<Long> get() = items.map { it.uploadId }

    fun append(
        text: String,
        cursor: Int,
        uploadId: Long,
        previewUri: Uri,
        isVideo: Boolean,
    ): Triple<ComposerAttachments, String, Int> {
        val index = (items.maxOfOrNull { it.index } ?: 0) + 1
        val existing = syncReferences(text).items
        val position = cursor.coerceIn(0, text.length)
        val inside = existing.find { it.referenced && position > it.offset && position < it.offset + it.token.length }
        val at = inside?.let { it.offset + it.token.length } ?: position
        val attachment = ComposerAttachment(index, uploadId, previewUri, isVideo, offset = at)
        val token = attachment.token
        val nextText = text.replaceRange(at, at, token)
        val shifted = existing.map { if (it.offset < at) it else it.copy(offset = it.offset + token.length) }
        return Triple(ComposerAttachments(shifted + attachment, nextText), nextText, at + token.length)
    }

    fun removeAt(text: String, index: Int): Pair<ComposerAttachments, String> {
        val snapshot = syncReferences(text)
        val target = snapshot.items.find { it.index == index } ?: return snapshot to text
        val remaining = snapshot.items - target
        val next = if (target.referenced) text.removeRange(target.offset, target.offset + target.token.length) else text
        val shifted = remaining.map {
            if (target.referenced && it.offset > target.offset) it.copy(offset = it.offset - target.token.length) else it
        }
        return ComposerAttachments(shifted, if (shifted.isEmpty()) "" else next) to next
    }

    fun syncFrom(uploads: Map<Long, AttachmentUpload>): ComposerAttachments {
        if (items.isEmpty()) return this
        val next = items.map { item ->
            val upload = uploads[item.uploadId] ?: return@map item
            item.copy(status = upload.status, uploaded = upload.uploaded, error = upload.error, progress = upload.progress, canRetry = upload.canRetry)
        }
        return if (next == items) this else copy(items = next)
    }

    fun syncReferences(text: String): ComposerAttachments {
        if (items.isEmpty() || source == text) return this
        val edit = DraftEdit(source, text)
        return ComposerAttachments(items.map { item ->
            val at = edit.move(item.offset, item.token.length)
            item.copy(offset = if (at >= 0 && text.startsWith(item.token, at)) at else -1)
        }, text)
    }

    fun resolve(text: String): String {
        val referenced = syncReferences(text).items.filter { it.referenced }.sortedBy { it.offset }
        if (referenced.isEmpty()) return text
        return buildString {
            var from = 0
            for (item in referenced) {
                val receipt = item.uploaded?.markdown
                check(item.status == AttachmentUpload.Status.Done && !receipt.isNullOrBlank()) { item.error ?: "附件尚未取得上传回执" }
                append(text, from, item.offset)
                if (isNotEmpty() && last() != '\n') append('\n')
                append(receipt)
                from = item.offset + item.token.length
                if (from < text.length && text[from] != '\n') append('\n')
            }
            append(text, from, text.length)
        }
    }
}
