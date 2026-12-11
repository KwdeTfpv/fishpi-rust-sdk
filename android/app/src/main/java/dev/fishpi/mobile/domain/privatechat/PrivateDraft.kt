package dev.fishpi.mobile.domain.privatechat

import android.net.Uri
import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.shared.message.ChatQuote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*

internal data class PeerDraft(val text: String = "", val quote: ChatQuote? = null,
    val attachments: ComposerAttachments = ComposerAttachments(), val cursor: Int = 0,
    val cursorRequest: Int? = null, val focus: Boolean = false, val revision: Long = 0)

internal class PrivateDraft(handle: Long, queue: AttachmentUploadQueue, scope: CoroutineScope) {
    private val data = MutableStateFlow(PeerDraft())
    val state = data.asStateFlow()
    private val uploads = UploadSession(handle, queue)
    init {
        uploads.watch(scope, { data.value.attachments }) { next -> data.update { it.copy(attachments = next) } }
    }
    fun edit(text: String) = data.update { if (it.text == text) it else it.copy(text = text, attachments = it.attachments.syncReferences(text), revision = it.revision + 1) }
    fun cursor(position: Int) = data.update { it.copy(cursor = position.coerceIn(0, it.text.length)) }
    fun cursorHandled() = data.update { it.copy(cursorRequest = null) }
    fun focusHandled() = data.update { it.copy(focus = false) }
    fun quote(value: ChatQuote?) = data.update { it.copy(quote = value, focus = value != null, revision = it.revision + 1) }
    fun insert(value: String) = data.update {
        val at = it.cursor.coerceIn(0, it.text.length); val text = it.text.replaceRange(at, at, value)
        it.copy(text = text, attachments = it.attachments.syncReferences(text), cursor = at + value.length, cursorRequest = at + value.length, revision = it.revision + 1)
    }
    fun attach(uri: Uri, isVideo: Boolean) {
        val owner = data.value
        val (attachments, text, pos) = uploads.attach(owner.attachments, owner.text, owner.cursor, uri, isVideo)
        data.value = owner.copy(text = text, cursor = pos, cursorRequest = pos, attachments = attachments, revision = owner.revision + 1)
    }
    fun remove(index: Int) {
        val owner = data.value
        val (attachments, text) = uploads.remove(owner.attachments, owner.text, index) ?: return
        data.value = owner.copy(text = text, attachments = attachments, cursor = owner.cursor.coerceAtMost(text.length), revision = owner.revision + 1)
    }
    fun retry(index: Int) { data.value.attachments.items.find { it.index == index }?.let { uploads.retry(it.uploadId) } }
    suspend fun resolve(snapshot: PeerDraft): String {
        val attachments = uploads.settled(snapshot.attachments, snapshot.text)
        check(attachments.items.none { it.referenced && (it.status != AttachmentUpload.Status.Done || it.uploaded?.markdown.isNullOrBlank()) }) { "附件上传失败，请重试或移除附件" }
        val body = attachments.resolve(snapshot.text).trim()
        return snapshot.quote?.appendTo(body, "https://fishpi.cn/chat#${snapshot.quote.messageId}", "私信引用") ?: body
    }
    fun commit(revision: Long) {
        if (revision != data.value.revision) return
        val ids = data.value.attachments.allUploadIds
        data.value = PeerDraft(revision = revision + 1, cursorRequest = 0)
        uploads.remove(ids)
    }
    fun close() { uploads.remove(data.value.attachments.allUploadIds); data.value = PeerDraft() }
}
