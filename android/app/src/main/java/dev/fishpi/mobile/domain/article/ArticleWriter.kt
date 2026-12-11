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

internal class ArticleWriter(context: Context, private val owner: Long) {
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
        openJob?.cancel()
        openFailed = null
        error = null
        draftLoading = true
        openJob = scope.launch {
            try {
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
                draftLoading = false
            }
        }
    }

    fun edit(next: ArticleForm) {
        if (locked) return
        form = next
        invalid = null
        error = null
    }

    fun listDrafts() {
        loadingDrafts = true
        draftsError = null
        scope.launch {
            try {
                val r = articleRead { ArticlePages.drafts(owner, 1) }
                drafts = r.rows().map { row ->
                    ArticleDraft(
                        row.getString("id"), row.optString("title"), row.optString("tags"),
                        row.optString("summary"), articleTime(row.optLong("updatedAt")),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                draftsError = e.articleError()
            } finally {
                loadingDrafts = false
            }
        }
    }

    fun delete(id: String) {
        if (deleteJob?.isActive == true) return
        deleteJob = scope.launch {
            try {
                articleRead { ArticlePages.deleteDraft(owner, id, UUID.randomUUID().toString()) }
                drafts = drafts.filterNot { it.id == id }
                notice = "草稿已删除"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                draftsError = e.articleError()
            }
        }
    }

    fun payload(publishing: Boolean): String? {
        invalid = null
        val content = try { body.resolved() } catch (e: Exception) { error = e.message ?: "正文附件未完成"; return null }
        val paid = try { reward.resolved() } catch (e: Exception) { error = e.message ?: "打赏附件未完成"; return null }
        val value = form.copy(content = content, rewardContent = paid, tags = normalizedArticleTags(form.tags))
        value.validationIssue(publishing, saved)?.let { issue ->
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
        busy = true
        error = null
        scope.launch {
            try {
                val key = UUID.randomUUID().toString()
                val r = articleRead { ArticlePages.saveDraft(owner, form.draftId, values, key) }
                val actual = r.optString("id").trim().takeUnless { it.isBlank() || it == "null" } ?: form.draftId
                if (actual.isBlank()) {
                    submittedWithoutId = true
                    needsDraftCheck = true
                    error = "服务已接受保存，但没有返回草稿编号。请检查草稿箱，避免重复创建。"
                } else {
                    form = form.copy(draftId = actual)
                    saved = form.copy(content = body.text, rewardContent = reward.text)
                    notice = "草稿已保存"
                    listDrafts()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.articleError()
            } finally {
                busy = false
            }
        }
    }

    fun requestPublish() {
        if (locked || confirming) return
        if (payload(true) != null) confirming = true
    }
    fun cancelPublish() { confirming = false }

    fun publish(good: Boolean) {
        if (locked || !confirming) return
        confirming = false
        val values = payload(true) ?: return
        busy = true
        error = null
        scope.launch {
            try {
                val key = UUID.randomUUID().toString()
                val r = articleRead { ArticlePages.publish(owner, form.draftId, values, good, key) }
                val id = r.optString("id").trim()
                if (id.isBlank() || id == "null") {
                    submittedWithoutId = true
                    needsDraftCheck = form.draftId.isBlank()
                    error = "服务已接受发布，但未返回文章编号。请到帖子列表核对，不要重复发布。"
                } else {
                    published = id
                    notice = "帖子已发布"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.articleError()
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
