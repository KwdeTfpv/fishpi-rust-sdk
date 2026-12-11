package dev.fishpi.mobile.domain.feed

import android.content.Context
import dev.fishpi.mobile.data.AttachmentUpload
import dev.fishpi.mobile.data.AttachmentUploadQueue
import dev.fishpi.mobile.data.ComposerAttachments
import dev.fishpi.mobile.data.HomeFeedAccount
import dev.fishpi.mobile.data.HomeFeedReviews
import dev.fishpi.mobile.data.PublicationIntent
import dev.fishpi.mobile.data.UploadSession
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.homeFeedError
import dev.fishpi.mobile.data.isHomeFeedRejection
import dev.fishpi.mobile.utils.appendDraftBlock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class FeedController(context: Context, val sessionHandle: Long, val userName: String) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val api = HomeFeedAccount(sessionHandle)
    private val reviews = HomeFeedReviews(context, sessionHandle)
    private val reader = FeedReader(scope, api, sessionHandle)
    val timeline = reader.timeline
    private val queue = AttachmentUploadQueue.shared(context)
    private val uploads = UploadSession(sessionHandle, queue)
    private val _draft = MutableStateFlow(FeedDraft(status = FeedPublishStatus.Restoring))
    val draft = _draft.asStateFlow()
    private var attachments = ComposerAttachments()
    private var pending: PublicationIntent? = null
    private var closed = false

    init {
        restore()
        uploads.watch(scope, { attachments }) { updateAttachments(it) }
    }

    fun setActive(active: Boolean) { if (!closed) reader.setActive(active) }

    fun dispatch(action: FeedAction) {
        if (closed) return
        when (action) {
            FeedAction.Refresh -> reader.refresh()
            FeedAction.Older -> reader.older()
            FeedAction.Reconnect -> reader.reconnect()
            is FeedAction.Edit -> ifEditable { setText(action.text) }
            is FeedAction.PickAttachment -> ifEditable {
                val (next, input) = try { uploads.attach(attachments, _draft.value.text, _draft.value.text.length, action.uri, action.video) }
                catch (_: IllegalStateException) { fail("无法添加该来源的附件，请确认当前账号并重新选择。"); return@ifEditable }
                catch (_: SecurityException) { fail("没有读取附件的权限，请重新选择。"); return@ifEditable }
                setText(input, next)
            }
            is FeedAction.RemoveAttachment -> ifEditable {
                val item = attachments.items.find { it.uploadId == action.id } ?: return@ifEditable
                val (next, input) = uploads.remove(attachments, _draft.value.text, item.index) ?: return@ifEditable
                setText(input, next)
            }
            is FeedAction.RetryAttachment -> ifEditable {
                if (_draft.value.attachments.any { it.id == action.id && it.canRetry }) uploads.retry(action.id)
            }
            is FeedAction.PickerError -> ifEditable { _draft.update { it.copy(error = action.message) } }
            is FeedAction.PickEmoji -> ifEditable {
                setText(appendDraftBlock(_draft.value.text, action.markdown))
            }
            FeedAction.Publish -> ifEditable { publish() }
            FeedAction.RestorePublication -> if (_draft.value.status == FeedPublishStatus.RecoveryFailed) restore()
            FeedAction.CheckPublication -> if (_draft.value.status == FeedPublishStatus.Unconfirmed) pending?.let { intent ->
                _draft.update { it.copy(status = FeedPublishStatus.Checking, error = null) }
                scope.launch { submit(intent, review = true) }
            }
            FeedAction.Discard -> ifEditable { clearDraft() }
            FeedAction.ConsumePublication -> _draft.update { it.copy(published = false) }
        }
    }

    private inline fun ifEditable(block: () -> Unit) { if (_draft.value.editable && !_draft.value.published) block() }

    private fun setText(text: String, next: ComposerAttachments = attachments) {
        attachments = next.syncReferences(text)
        _draft.update { it.copy(text = text, attachments = attachments.cards(), error = null) }
    }

    private fun updateAttachments(next: ComposerAttachments) {
        attachments = next
        _draft.update { it.copy(attachments = next.cards()) }
    }

    private fun ComposerAttachments.cards() = items.map {
        FeedAttachment(it.uploadId, it.index, it.previewUri, it.isVideo, it.referenced,
            when (it.status) {
                AttachmentUpload.Status.Uploading -> FeedAttachment.Status.Uploading
                AttachmentUpload.Status.Done -> FeedAttachment.Status.Uploaded
                AttachmentUpload.Status.Failed -> FeedAttachment.Status.Failed
            }, it.statusLabel, it.canRetry)
    }

    private fun restore() {
        _draft.update { it.copy(status = FeedPublishStatus.Restoring, error = null) }
        scope.launch {
            try {
                val saved = reviews.publication()
                pending = saved
                if (saved == null) _draft.update { it.copy(status = FeedPublishStatus.Idle) }
                else {
                    uploads.clear(attachments)
                    attachments = ComposerAttachments()
                    _draft.value = FeedDraft(text = saved.content, status = FeedPublishStatus.Unconfirmed)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _draft.update { it.copy(status = FeedPublishStatus.RecoveryFailed, error = homeFeedError(e, "无法读取本机待核对记录，暂不允许发布。")) } }
        }
    }

    private fun publish() {
        val raw = _draft.value.text
        if (raw.isBlank()) return
        val referenced = attachments.syncReferences(raw)
        _draft.update { it.copy(status = FeedPublishStatus.WaitingForUploads, error = null) }
        scope.launch {
            val ids = referenced.items.filter { it.referenced }.map { it.uploadId }
            val settled = uploads.settled(referenced, raw)
            updateAttachments(settled)
            if (ids.any { uploads.progress().value[it]?.uploaded?.markdown.isNullOrBlank() }) {
                fail("引用的附件尚未成功上传，请核对附件状态，重试或移除后再发布。")
                return@launch
            }
            val text = try { settled.resolve(raw).trim() }
            catch (e: IllegalStateException) { fail(e.message ?: "附件引用无效，请检查后再发布。"); return@launch }
            if (text.codePointCount(0, text.length) !in 1..512) {
                fail("发布正文（含附件链接）去除首尾空白后须为 1 至 512 个字符。")
                return@launch
            }
            val intent = PublicationIntent(text)
            try { reviews.save(intent) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                _draft.update { it.copy(status = FeedPublishStatus.RecoveryFailed, error = homeFeedError(e, "无法保存核对记录，此次请求未发送。")) }
                return@launch
            }
            pending = intent
            _draft.update { it.copy(status = FeedPublishStatus.Sending) }
            submit(intent, review = false)
        }
    }

    private suspend fun submit(intent: PublicationIntent, review: Boolean) {
        val rejection: String? = try {
            val receipt = api.publish(intent)
            if (!reviews.owns(receipt.authorId)) throw AccountFailure("protocol")
            null
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val message = when {
                e is AccountFailure && e.status == 422 -> "内容未通过审核，请修改后发布。"
                e is AccountFailure && e.status == 403 && e.code != "insufficient_scope" -> "服务拒绝发布，请检查手机绑定及发布权限。"
                else -> homeFeedError(e, "未取得发布回执")
            }
            if (!e.isHomeFeedRejection() || (review && e is AccountFailure && (e.status in listOf(401, 403, 429) || e.code == "insufficient_scope"))) {
                _draft.update { it.copy(status = FeedPublishStatus.Unconfirmed, error = message) }
                return
            }
            message
        }
        try { reviews.finish(intent) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            _draft.update { it.copy(status = FeedPublishStatus.Unconfirmed, error = (rejection ?: "已取得发布回执。") + " 无法移除本机核对记录。") }
            return
        }
        pending = null
        if (rejection != null) fail(rejection) else {
            clearDraft(published = true)
            reader.refresh()
        }
    }

    private fun fail(message: String) { _draft.update { it.copy(status = FeedPublishStatus.Idle, error = message) } }

    private fun clearDraft(published: Boolean = false) {
        uploads.clear(attachments)
        attachments = ComposerAttachments()
        _draft.value = FeedDraft(published = published)
    }

    fun close() {
        closed = true
        reader.setActive(false)
        scope.cancel()
        uploads.clear(attachments)
    }
}
