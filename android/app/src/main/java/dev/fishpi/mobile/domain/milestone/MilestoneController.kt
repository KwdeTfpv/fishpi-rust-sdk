package dev.fishpi.mobile.domain.milestone

import android.content.Context
import android.net.Uri
import dev.fishpi.mobile.data.AttachmentUpload
import dev.fishpi.mobile.data.AttachmentUploadQueue
import dev.fishpi.mobile.data.MilestoneEvent
import dev.fishpi.mobile.data.MilestoneReceipt
import dev.fishpi.mobile.data.MilestoneSubmission
import dev.fishpi.mobile.data.MilestonesAccount
import dev.fishpi.mobile.data.UploadSession
import dev.fishpi.mobile.data.account.AccountFailure
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import dev.fishpi.mobile.data.Submission
import dev.fishpi.mobile.data.SubmissionJournal
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class MilestoneScreen { Timeline, Compose, Submissions }

internal data class MilestoneTimelineState(
    val events: List<MilestoneEvent> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = true,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingOlder: Boolean = false,
    val error: String? = null,
    val olderError: String? = null,
)

internal data class MilestoneComposeState(
    val title: String = "",
    val date: String = today(),
    val endDate: String = "",
    val text: String = "",
    val link: String = "",
    val uploadId: Long? = null,
    val previewUri: Uri? = null,
    val isVideo: Boolean = false,
    val uploading: Boolean = false,
    val uploadProgress: Int = -2,
    val uploadError: String? = null,
    val canRetry: Boolean = false,
    val uploadedUrl: String? = null,
    val caption: String = "",
    val submitting: Boolean = false,
    val confirm: Boolean = false,
    val submitted: Boolean = false,
    val unknown: Boolean = false,
    val reviewKey: String? = null,
    val checking: Boolean = false,
    val error: String? = null,
    val receipt: MilestoneReceipt? = null,
) {
    val canSubmit: Boolean
        get() = !submitting && !submitted && !unknown && !uploading &&
            title.isNotBlank() && text.isNotBlank() && date.isNotBlank()
}

internal data class MilestoneSubmissionsState(
    val rows: List<MilestoneSubmission> = emptyList(),
    val filter: String? = null,
    val page: Int = 1,
    val hasMore: Boolean = true,
    val loading: Boolean = true,
    val loadingOlder: Boolean = false,
    val error: String? = null,
    val olderError: String? = null,
    val detail: MilestoneSubmission? = null,
    val detailLoading: Boolean = false,
    val notice: String? = null,
)

internal class MilestoneController(context: Context, private val handle: Long, account: String) {
    private val journal = SubmissionJournal(context, handle, account, "milestone")
    private var pending: Submission? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val api = MilestonesAccount(handle)
    private val uploads = UploadSession(handle, AttachmentUploadQueue.shared(context))

    private val _screen = MutableStateFlow(MilestoneScreen.Timeline)
    val screen: StateFlow<MilestoneScreen> = _screen.asStateFlow()

    private val _timeline = MutableStateFlow(MilestoneTimelineState())
    val timeline: StateFlow<MilestoneTimelineState> = _timeline.asStateFlow()

    private val _compose = MutableStateFlow(MilestoneComposeState())
    val compose: StateFlow<MilestoneComposeState> = _compose.asStateFlow()

    private val _submissions = MutableStateFlow(MilestoneSubmissionsState())
    val submissions: StateFlow<MilestoneSubmissionsState> = _submissions.asStateFlow()

    init {
        observeUploads()
        refresh()
    }

    fun close() {
        scope.cancel()
        _compose.value.uploadId?.let { uploads.remove(it) }
    }

    fun openTimeline() {
        _screen.value = MilestoneScreen.Timeline
    }

    fun refresh() {
        if (_timeline.value.refreshing) return
        val first = _timeline.value.events.isEmpty()
        _timeline.update { it.copy(refreshing = true, loading = first, error = null) }
        scope.launch {
            runCatching { api.timeline(1) }
                .onSuccess { page ->
                    _timeline.update {
                        it.copy(
                            events = page.rows.sortedByDescending(MilestoneEvent::date),
                            page = 1,
                            hasMore = page.hasMore,
                            loading = false,
                            refreshing = false,
                            error = null,
                        )
                    }
                }
                .onFailure { error ->
                    _timeline.update {
                        it.copy(loading = false, refreshing = false, error = milestoneFailure(error))
                    }
                }
        }
    }

    fun older() {
        val current = _timeline.value
        if (current.loadingOlder || current.loading || current.refreshing || !current.hasMore) return
        _timeline.update { it.copy(loadingOlder = true, olderError = null) }
        scope.launch {
            runCatching { api.timeline(current.page + 1) }
                .onSuccess { page ->
                    _timeline.update {
                        it.copy(
                            events = (it.events + page.rows).distinctBy(MilestoneEvent::id)
                                .sortedByDescending(MilestoneEvent::date),
                            page = page.page,
                            hasMore = page.hasMore,
                            loadingOlder = false,
                            olderError = null,
                        )
                    }
                }
                .onFailure { error ->
                    _timeline.update {
                        it.copy(loadingOlder = false, olderError = milestoneFailure(error))
                    }
                }
        }
    }

    fun openCompose() {
        if (_compose.value.submitting) return
        _screen.value = MilestoneScreen.Compose
        _compose.value = MilestoneComposeState(submitting = true)
        scope.launch { restore() }
    }

    fun closeCompose() {
        if (_compose.value.submitting) return
        _compose.value.uploadId?.let { uploads.remove(it) }
        _compose.value = MilestoneComposeState()
        _screen.value = MilestoneScreen.Timeline
    }

    fun setTitle(value: String) = _compose.update { it.copy(title = value.take(255), error = null) }
    fun setDate(value: String) = _compose.update { it.copy(date = value.take(10), error = null) }
    fun setEndDate(value: String) = _compose.update { it.copy(endDate = value.take(10), error = null) }
    fun setText(value: String) = _compose.update { it.copy(text = value.take(102400), error = null) }
    fun setLink(value: String) = _compose.update { it.copy(link = value.take(1024), error = null) }
    fun setCaption(value: String) = _compose.update { it.copy(caption = value.take(255)) }

    fun pickerFailed(message: String) = _compose.update { it.copy(uploadError = message) }

    fun attach(uri: Uri, isVideo: Boolean) {
        val current = _compose.value
        if (current.submitting || current.unknown || current.submitted) return
        runCatching { uploads.enqueue(uri, isVideo) }
            .onSuccess { id ->
                current.uploadId?.takeIf { it != id }?.let { uploads.remove(it) }
                _compose.update {
                    it.copy(
                        uploadId = id,
                        previewUri = uri,
                        isVideo = isVideo,
                        uploading = true,
                        uploadProgress = -2,
                        uploadError = null,
                        canRetry = false,
                        uploadedUrl = null,
                    )
                }
            }
            .onFailure { error ->
                _compose.update { it.copy(uploadError = error.message ?: "无法添加附件") }
            }
    }

    fun removeAttachment() {
        _compose.value.uploadId?.let { uploads.remove(it) }
        _compose.update {
            it.copy(
                uploadId = null,
                previewUri = null,
                uploading = false,
                uploadProgress = -2,
                uploadError = null,
                canRetry = false,
                uploadedUrl = null,
                caption = "",
            )
        }
    }

    fun retryAttachment() {
        val id = _compose.value.uploadId ?: return
        uploads.retry(id)
    }

    fun askSubmit() {
        val state = _compose.value
        if (!state.canSubmit) return
        val problem = validate(state)
        if (problem != null) {
            _compose.update { it.copy(error = problem) }
            return
        }
        _compose.update { it.copy(confirm = true, error = null) }
    }

    fun dismissConfirm() = _compose.update { it.copy(confirm = false) }

    fun submit() {
        val state = _compose.value
        if (state.submitting || state.submitted || state.unknown) return
        val problem = validate(state)
        if (problem != null) {
            _compose.update { it.copy(confirm = false, error = problem) }
            return
        }
        if (state.uploadId != null && state.uploadedUrl == null) {
            val message = if (state.uploadError != null) "附件上传失败，请重试或移除附件" else "请等待附件上传完成后再提交"
            _compose.update { it.copy(confirm = false, error = message) }
            return
        }
        if (state.uploadId == null && state.caption.isNotBlank()) {
            _compose.update { it.copy(confirm = false, error = "请先添加附件，再填写附件说明") }
            return
        }
        if (!state.confirm) return
        val body = JSONObject().put("title", state.title.trim()).put("date", state.date.trim())
            .put("end", state.endDate.trim()).put("text", state.text).put("link", state.link.trim())
            .put("url", state.uploadedUrl.orEmpty()).put("video", state.isVideo).put("caption", state.caption.trim())
        send(Submission(body.toString()), false)
    }

    private suspend fun restore(failure: String? = null) {
        try {
            pending = journal.pending()
            val request = pending
            if (request == null) {
                _compose.update { it.copy(submitting = false, checking = false, unknown = false, error = failure) }
                return
            }
            val data = JSONObject(request.body)
            _compose.value.uploadId?.let { uploads.remove(it) }
            _compose.value = MilestoneComposeState(
                title = data.getString("title"), date = data.getString("date"), endDate = data.getString("end"),
                text = data.getString("text"), link = data.getString("link"), isVideo = data.getBoolean("video"),
                uploadedUrl = data.getString("url").ifBlank { null }, caption = data.getString("caption"),
                unknown = true, reviewKey = request.key, error = failure,
            )
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            pending = null
            _compose.update { it.copy(submitting = false, checking = false, unknown = true, error = "无法读取待核对记录，请检查存储后重试。") }
        }
    }

    fun stopTracking(key: String) {
        val request = pending?.takeIf { it.key == key } ?: return
        if (_compose.value.submitting || !_compose.value.unknown) return
        _compose.update { it.copy(submitting = true, checking = true) }
        scope.launch {
            try {
                journal.stopTracking(request)
                pending = null
                _compose.value = MilestoneComposeState()
                openTimeline()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { restore("未能结束核对，请检查存储或等待提交完成。") }
        }
    }

    fun checkUnknown() {
        val state = _compose.value
        if (!state.unknown || state.submitting) return
        val request = pending
        if (request != null) send(request, true) else {
            _compose.update { it.copy(submitting = true, checking = true) }
            scope.launch { restore() }
        }
    }

    private fun send(request: Submission, replay: Boolean) {
        _compose.update { it.copy(submitting = true, checking = replay, confirm = false, error = null) }
        scope.launch {
            val receipt = try {
                journal.execute(request, replay) {
                    val data = JSONObject(request.body)
                    api.submit(request.key, data.getString("title"), data.getString("date"), data.getString("end"),
                        data.getString("text"), data.getString("link"), data.getString("url"),
                        if (data.getBoolean("video")) "video" else "image", data.getString("caption"))
                        .also { check(it.id.isNotBlank() && it.id != "null") }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                restore(milestoneFailure(e, "未取得有效投稿回执，请检查内容及网络。"))
                return@launch
            }
            pending = null
            _compose.value.uploadId?.let { uploads.remove(it) }
            _compose.value = MilestoneComposeState(submitted = true, receipt = receipt)
            _submissions.value = MilestoneSubmissionsState(notice = "已确认投稿 ${receipt.id}，请查看最新审核状态")
            _screen.value = MilestoneScreen.Submissions
            loadSubmissions(reset = true)
        }
    }

    fun openSubmissions() {
        _screen.value = MilestoneScreen.Submissions
        loadSubmissions(reset = true)
    }

    fun setFilter(status: String?) {
        if (_submissions.value.filter == status && _submissions.value.rows.isNotEmpty()) return
        _submissions.update { it.copy(filter = status, notice = null) }
        loadSubmissions(reset = true)
    }

    fun refreshSubmissions() = loadSubmissions(reset = true)

    fun olderSubmissions() {
        val state = _submissions.value
        if (state.loading || state.loadingOlder || !state.hasMore) return
        _submissions.update { it.copy(loadingOlder = true, olderError = null) }
        scope.launch {
            runCatching { api.submissions(state.filter, state.page + 1) }
                .onSuccess { page ->
                    _submissions.update {
                        it.copy(
                            rows = (it.rows + page.rows).distinctBy { row -> row.event.id },
                            page = page.page,
                            hasMore = page.hasMore,
                            loadingOlder = false,
                            olderError = null,
                        )
                    }
                }
                .onFailure { error ->
                    _submissions.update {
                        it.copy(loadingOlder = false, olderError = milestoneFailure(error))
                    }
                }
        }
    }

    fun openDetail(id: String) {
        _submissions.update { it.copy(detailLoading = true) }
        scope.launch {
            runCatching { api.submission(id) }
                .onSuccess { detail ->
                    _submissions.update { it.copy(detail = detail, detailLoading = false) }
                }
                .onFailure { error ->
                    _submissions.update {
                        it.copy(detailLoading = false, error = milestoneFailure(error, "无法读取投稿详情"))
                    }
                }
        }
    }

    fun closeDetail() = _submissions.update { it.copy(detail = null) }

    fun clearNotice() = _submissions.update { it.copy(notice = null) }

    private fun loadSubmissions(reset: Boolean) {
        val state = _submissions.value
        if (!reset && (state.loading || state.loadingOlder || !state.hasMore)) return
        val page = if (reset) 1 else state.page + 1
        _submissions.update {
            if (reset) it.copy(loading = true, error = null, rows = emptyList(), page = 1, hasMore = true)
            else it.copy(loadingOlder = true, olderError = null)
        }
        scope.launch {
            runCatching { api.submissions(state.filter, page) }
                .onSuccess { listing ->
                    _submissions.update {
                        it.copy(
                            rows = if (reset) listing.rows else (it.rows + listing.rows).distinctBy { row -> row.event.id },
                            page = listing.page,
                            hasMore = listing.hasMore,
                            loading = false,
                            loadingOlder = false,
                            error = null,
                            olderError = null,
                        )
                    }
                }
                .onFailure { error ->
                    _submissions.update {
                        if (reset) it.copy(loading = false, error = milestoneFailure(error))
                        else it.copy(loadingOlder = false, olderError = milestoneFailure(error))
                    }
                }
        }
    }

    private fun observeUploads() {
        scope.launch {
            uploads.progress().collect { snapshot ->
                val id = _compose.value.uploadId ?: return@collect
                val upload = snapshot[id] ?: return@collect
                _compose.update { current ->
                    if (current.uploadId != id) current
                    else current.copy(
                        uploading = upload.status == AttachmentUpload.Status.Uploading,
                        uploadProgress = upload.progress,
                        uploadError = upload.error,
                        canRetry = upload.canRetry,
                        uploadedUrl = upload.uploaded?.url,
                    )
                }
            }
        }
    }

    private fun validate(state: MilestoneComposeState): String? {
        if (state.title.isBlank()) return "请填写大事记标题"
        if (state.title.trim().length > 255) return "标题不能超过 255 个字符"
        if (!validDate(state.date)) return "请按 YYYY-MM-DD 填写发生日期"
        if (state.endDate.isNotBlank()) {
            if (!validDate(state.endDate)) return "请按 YYYY-MM-DD 填写结束日期"
            if (state.endDate < state.date) return "结束日期不能早于发生日期"
        }
        if (state.text.isBlank()) return "请填写大事记正文"
        if (state.text.length > 102400) return "正文不能超过 102400 个字符"
        if (state.link.isNotBlank() && !state.link.startsWith("/") && !state.link.startsWith("http://") && !state.link.startsWith("https://")) {
            return "链接需要以 / 或 http(s):// 开头"
        }
        if (state.link.length > 1024) return "链接过长"
        if (state.caption.length > 255) return "附件说明不能超过 255 个字符"
        return null
    }

    private fun validDate(value: String): Boolean {
        if (!Regex("""\d{4}-\d{2}-\d{2}""").matches(value)) return false
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        format.isLenient = false
        return runCatching { format.parse(value) != null && format.format(format.parse(value)!!) == value }.getOrDefault(false)
    }
}

private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun milestoneFailure(error: Throwable, fallback: String = "加载失败，请稍后重试"): String {
    val failure = error as? AccountFailure ?: return fallback
    return when {
        failure.kind == "expired" -> "登录已失效，请重新登录"
        failure.kind == "network" -> "网络请求未获确认，请稍后重试"
        failure.kind == "protocol" -> "服务返回异常，请稍后重试"
        failure.kind == "api" && failure.status == 401 -> "登录已失效，请重新登录"
        failure.kind == "api" && failure.status == 403 -> "没有权限执行此操作"
        failure.kind == "api" && failure.status == 404 -> "内容不存在或已下线"
        failure.kind == "api" && failure.status == 422 -> "提交内容不符合要求"
        failure.kind == "api" && failure.code == "rate_limited" -> "操作过于频繁，请稍后再试"
        else -> fallback
    }
}
