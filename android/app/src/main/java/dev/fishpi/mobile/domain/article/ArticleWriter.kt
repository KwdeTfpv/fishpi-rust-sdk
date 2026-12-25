package dev.fishpi.mobile.domain.article

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.fishpi.mobile.data.ArticlePages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

internal class ArticleWriter(context: Context, private val owner: Long, account: String, private val refreshActivity: () -> Unit) {
    private val journal = dev.fishpi.mobile.data.SubmissionJournal(context, owner, account, "writer")
    private var pending: dev.fishpi.mobile.data.Submission? = null
    var draftsMore by mutableStateOf(false)
        private set
    private var draftsPage = 0
    private var retryAppend = false
    private var draftsJob: Job? = null
    private var preview: String? = null
    var summary by mutableStateOf("")
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val body = ArticleMedia(context, owner, scope)
    val reward = ArticleMedia(context, owner, scope)
    var form by mutableStateOf(ArticleForm())
        private set
    var saved: ArticleForm? = null
        private set
    var drafts by mutableStateOf<List<ArticleDraft>>(emptyList())
        private set
    var draftsError by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
    var notice by mutableStateOf<String?>(null)
    var invalid by mutableStateOf<String?>(null)
        private set
    var loadingDrafts by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var openFailed by mutableStateOf<String?>(null)
        private set
    var draftLoading by mutableStateOf(false)
        private set
    var published by mutableStateOf<String?>(null)
        private set
    var submittedWithoutId by mutableStateOf(false)
        private set
    var needsDraftCheck by mutableStateOf(false)
        private set
    var confirming by mutableStateOf(false)
        private set
    var instance by mutableStateOf(0)
        private set
    val locked: Boolean get() = busy || draftLoading || openFailed != null || submittedWithoutId || published != null
    val dirty: Boolean get() = form.copy(content = body.text, rewardContent = reward.text) != saved
    private var openJob: Job? = null
    private var deleteJob: Job? = null

    init { newForm() }

    fun newForm() {
        openJob?.cancel()
        deleteJob?.cancel()
        form = ArticleForm()
        saved = ArticleForm()
        error = null
        invalid = null
        openFailed = null
        draftLoading = false
        published = null
        submittedWithoutId = false
        needsDraftCheck = false
        confirming = false
        busy = false
        body.reset()
        reward.reset()
        instance += 1
    }

    fun open(id: String) {
        newForm()
        pending = null
        openFailed = null
        error = null
        draftLoading = true
        openJob = scope.launch {
            try {
                if (recover() || id.isBlank()) return@launch
                val r = articleRead { ArticlePages.openDraft(owner, id) }
                form = JSONObject(r.get("form").toString()).articleForm(id, true)
                saved = form
                body.reset(form.content)
                reward.reset(form.rewardContent)
                instance += 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                openFailed = id
                error = e.articleError()
            } finally {
                if (coroutineContext[Job]?.isActive == true) draftLoading = false
            }
        }
    }

    fun edit(next: ArticleForm) {
        if (locked) return
        form = next
        invalid = null
        error = null
    }

    fun retryDrafts() = listDrafts(retryAppend)

    fun listDrafts(append: Boolean = false) {
        if (append && (!draftsMore || loadingDrafts)) return
        draftsJob?.cancel()
        val next = if (append) draftsPage + 1 else 1
        retryAppend = append
        loadingDrafts = true
        draftsError = null
        draftsJob = scope.launch {
            try {
                val r = articleRead { ArticlePages.drafts(owner, next) }
                val rows = r.rows().map { row ->
                    ArticleDraft(
                        row.getString("id"), row.optString("title"), row.optString("tags"),
                        row.optString("summary"), articleTime(row.optLong("updatedAt")),
                    )
                }
                draftsMore = r.getBoolean("more")
                drafts = ((if (append) drafts else emptyList()) + rows).distinctBy { it.id }
                draftsPage = next
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                draftsError = e.articleError()
            } finally {
                if (coroutineContext[Job]?.isActive == true) loadingDrafts = false
            }
        }
    }

    fun delete(id: String) {
        if (loadingDrafts || deleteJob?.isActive == true) return
        loadingDrafts = true
        retryAppend = false
        draftsError = null
        deleteJob = scope.launch {
            try {
                articleRead { ArticlePages.deleteDraft(owner, id, UUID.randomUUID().toString()) }
                drafts = drafts.filterNot { it.id == id }
                notice = "草稿已删除"
                listDrafts()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loadingDrafts = false
                draftsError = "删除未确认，请刷新草稿箱核对。${e.articleError()}"
            }
        }
    }

    var validationAttempt by mutableStateOf(0)
        private set

    fun clearIssue() {
        if (locked) return
        invalid = null
        error = null
    }

    private fun payload(publishing: Boolean): String? {
        validationAttempt++
        clearIssue()
        val content = try { body.resolved() } catch (e: Exception) {
            invalid = "正文附件"
            error = e.message ?: "正文附件未完成"
            return null
        }
        val paid = try { reward.resolved() } catch (e: Exception) {
            invalid = "打赏附件"
            error = e.message ?: "打赏附件未完成"
            return null
        }
        val value = form.copy(content = content, rewardContent = paid, tags = normalizedArticleTags(form.tags))
        value.validationIssue(publishing)?.let { issue ->
            invalid = issue.first
            error = issue.second
            return null
        }
        return try {
            value.fields(!publishing).toString()
        } catch (e: Exception) {
            invalid = "奖励积分"
            error = e.message ?: "奖励积分格式无效"
            null
        }
    }

    fun save() {
        if (locked) return
        val values = payload(false) ?: return
        submit(values, null)
    }

    fun requestPublish() {
        if (locked || confirming) return
        preview = payload(true) ?: return
        summary = form.publishSummary()
        confirming = true
    }
    fun cancelPublish() { confirming = false }

    fun publish(good: Boolean) {
        if (locked || !confirming) return
        confirming = false
        val values = payload(true) ?: return
        if (values != preview) { requestPublish(); return }
        submit(values, good)
    }

    private fun submit(values: String, good: Boolean?) {
        val record = JSONObject().put("values", values).put("draft", form.draftId).put("good", good)
        send(dev.fishpi.mobile.data.Submission(record.toString()), false)
    }

    private suspend fun recover(): Boolean {
        val request = journal.pending() ?: return false
        val record = JSONObject(request.body)
        val draft = !record.has("good")
        val id = record.getString("draft")
        val values = JSONObject(record.getString("values"))
        form = values.articleForm(id, draft)
        body.reset(form.content)
        reward.reset(form.rewardContent)
        pending = request
        submittedWithoutId = true
        needsDraftCheck = draft
        summary = if (draft) "保存草稿：${form.title}" else (if (record.getBoolean("good")) "优质发布" else "普通发布") + "\n" + form.publishSummary()
        error = "上次${if (draft) "保存" else "发布"}结果未确认。请先核对，避免重复创建。"
        instance++
        return true
    }

    fun stopTracking() {
        val request = pending ?: return
        if (!submittedWithoutId || busy) return
        busy = true
        scope.launch {
            try {
                journal.stopTracking(request)
                pending = null
                newForm()
                notice = "已结束本机核对，未再次提交。"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "未能结束核对，请检查存储或等待提交完成。" }
            finally { busy = false }
        }
    }

    fun replay() {
        if (submittedWithoutId && !busy) pending?.let { send(it, true) }
    }

    private fun send(request: dev.fishpi.mobile.data.Submission, replay: Boolean) {
        busy = true
        error = null
        scope.launch {
            try {
                val record = JSONObject(request.body)
                val draft = !record.has("good")
                val original = record.getString("draft")
                val values = record.getString("values")
                val actual = journal.execute(request, replay) {
                    val r = articleRead {
                        if (draft) ArticlePages.saveDraft(owner, original, values, request.key)
                        else ArticlePages.publish(owner, original, values, record.getBoolean("good"), request.key)
                    }
                    r.getString("id").also {
                        check(it.isNotBlank() && it != "null" && (!draft || original.isBlank() || it == original))
                    }
                }
                pending = null
                submittedWithoutId = false
                needsDraftCheck = false
                if (draft) {
                    form = form.copy(draftId = actual)
                    saved = form.copy(content = body.text, rewardContent = reward.text)
                    notice = "草稿已保存"
                    listDrafts()
                    if (replay) open(actual)
                } else {
                    published = actual
                    notice = "帖子已发布"
                    if (record.optBoolean("good") && !JSONObject(values).optBoolean("anonymous")) refreshActivity()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                try {
                    if (!recover()) error = e.articleError()
                    else error = "${e.articleError()}。$error"
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { error = "无法读取提交记录，请检查设备存储后再核对。" }
            } finally {
                busy = false
            }
        }
    }

    fun close() {
        openJob?.cancel()
        deleteJob?.cancel()
        scope.cancel()
        body.reset()
        reward.reset()
    }
}
