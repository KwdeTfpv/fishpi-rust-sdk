package dev.fishpi.mobile.data

import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal class UploadSession(private val handle: Long, private val queue: AttachmentUploadQueue) {
    fun progress(): StateFlow<Map<Long, AttachmentUpload>> = queue.uploads(handle)

    fun watch(scope: CoroutineScope, attachments: () -> ComposerAttachments, onSync: (ComposerAttachments) -> Unit) {
        scope.launch { queue.stream(handle).collect { onSync(attachments().syncFrom(it)) } }
    }

    fun enqueue(uri: Uri, video: Boolean): Long = queue.enqueue(handle, uri, video)

    fun attach(
        attachments: ComposerAttachments,
        text: String,
        cursor: Int,
        uri: Uri,
        video: Boolean,
    ): Triple<ComposerAttachments, String, Int> {
        val id = enqueue(uri, video)
        try {
            val (next, value, position) = attachments.append(text, cursor, id, uri, video)
            return Triple(next.syncFrom(progress().value), value, position)
        } catch (failure: Throwable) {
            remove(id)
            throw failure
        }
    }

    fun remove(attachments: ComposerAttachments, text: String, index: Int): Pair<ComposerAttachments, String>? {
        val item = attachments.items.firstOrNull { it.index == index } ?: return null
        val next = attachments.removeAt(text, index)
        queue.remove(handle, item.uploadId)
        return next
    }

    fun remove(uploadId: Long) = queue.remove(handle, uploadId)

    fun remove(ids: Collection<Long>) = queue.remove(handle, ids)

    fun retry(uploadId: Long) = queue.retry(handle, uploadId)

    fun retry(attachments: ComposerAttachments, uploadId: Long) {
        if (attachments.items.any { it.uploadId == uploadId && it.canRetry }) retry(uploadId)
    }

    fun clear(attachments: ComposerAttachments) = queue.remove(handle, attachments.allUploadIds)

    suspend fun settled(attachments: ComposerAttachments, text: String): ComposerAttachments {
        val referenced = attachments.syncReferences(text)
        queue.awaitSettled(handle, referenced.pendingUploadIds)
        return referenced.syncFrom(queue.uploads(handle).value)
    }
}
