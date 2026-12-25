package dev.fishpi.mobile.domain.article

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.fishpi.mobile.data.AttachmentUpload
import dev.fishpi.mobile.data.AttachmentUploadQueue
import dev.fishpi.mobile.data.ComposerAttachments
import dev.fishpi.mobile.data.UploadSession
import kotlinx.coroutines.CoroutineScope

internal class ArticleMedia(context: Context, key: Long, scope: CoroutineScope) {
    private val uploads = UploadSession(key, AttachmentUploadQueue.shared(context.applicationContext))
    var text by mutableStateOf("")
        private set
    var attachments by mutableStateOf(ComposerAttachments())
        private set

    init {
        uploads.watch(scope, { attachments }) { attachments = it }
    }

    fun edit(value: String) {
        text = value
        attachments = attachments.syncReferences(value)
    }

    fun add(uri: Uri, video: Boolean, cursor: Int = text.length): Int {
        val (next, value, position) = uploads.attach(attachments, text, cursor, uri, video)
        attachments = next
        edit(value)
        return position
    }

    fun retry(id: Long) {
        if (id in attachments.allUploadIds) uploads.retry(id)
    }

    fun remove(index: Int) {
        val (next, value) = uploads.remove(attachments, text, index) ?: return
        attachments = next
        edit(value)
    }

    fun resolved(): String {
        val snapshot = attachments.syncReferences(text).syncFrom(uploads.progress().value)
        val failed = snapshot.items.firstOrNull { it.referenced && (it.status == AttachmentUpload.Status.Failed || (it.status == AttachmentUpload.Status.Done && it.uploaded?.markdown.isNullOrBlank())) }
        require(failed == null) { "附件 ${failed?.index} 上传失败，请重试或移除" }
        require(!snapshot.hasPendingUpload) { "附件正在上传，请稍后再试" }
        return snapshot.resolve(text)
    }

    fun reset(value: String = "") {
        val ids = attachments.allUploadIds
        attachments = ComposerAttachments()
        uploads.remove(ids)
        text = value
    }
}
