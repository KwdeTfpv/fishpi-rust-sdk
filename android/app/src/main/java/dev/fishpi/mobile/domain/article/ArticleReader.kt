package dev.fishpi.mobile.domain.article

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.fishpi.mobile.data.ArticlePages
import dev.fishpi.mobile.data.SessionStream
import dev.fishpi.mobile.data.Submission
import dev.fishpi.mobile.data.SubmissionJournal
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

internal enum class ArticleInteraction { Like, Dislike, Thank, Collect, Watch, Reward }

internal class ArticleReader(
    context: Context,
    private val owner: Long,
    val id: String,
    private val uid: String,
    private val refreshActivity: () -> Unit,
    val featuredId: String? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stream = object : SessionStream(5, id) {}
    private var retryJob: Job? = null
    val discussion = Discussion(owner, id, scope)
    var anonymous by mutableStateOf(false)
    var privateBody by mutableStateOf(false)
    val draft = ArticleMedia(context, owner, scope)
    var detail by mutableStateOf<ReadingArticle?>(null)
        private set
    var comments by mutableStateOf<List<ReadingComment>>(emptyList())
        private set
    var featuredError by mutableStateOf<String?>(null)
        private set
    val featured get() = comments.firstOrNull()?.takeIf { it.id == featuredId }
    var oldest by mutableStateOf(false)
        private set
    var hasMore by mutableStateOf(false)
        private set
    var heat by mutableStateOf<Int?>(null)
        private set
    var heatError by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var streamError by mutableStateOf<String?>(null)
        private set
    var actionError by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)
    var reply by mutableStateOf<ReadingComment?>(null)
    var busy by mutableStateOf(false)
        private set
    var visible by mutableStateOf(false)
        private set
    var sent by mutableStateOf(0)
        private set
    val commentable: Boolean get() = detail?.commentable == true
    val canAct: Boolean get() = visible && detail != null && !busy && error == null
    private val journal = SubmissionJournal(context, owner, uid, "comment-${android.net.Uri.encode(id)}")
    private var pending by mutableStateOf<Submission?>(null)
    val reviewKey get() = pending?.key
    var review by mutableStateOf<String?>(null)
        private set
    var reviewFailed by mutableStateOf(false)
        private set
    var checking by mutableStateOf(false)
        private set
    val canWrite: Boolean get() = canAct && !checking && !reviewFailed && review == null && commentable && (discussion.anchor != "orphaned" || reply != null)
    private var page = 0
    private var job: Job? = null
    private var attempt: Pair<String, String>? = null
    private var displayedThisVisit = false
    private var recordingRead = false

    fun isAuthor(authorUid: String) = authorUid.isNotBlank() && uid == authorUid
    fun isReadable(comment: ReadingComment) = comment.content != null
    fun displayed() {
        val article = detail ?: return
        if (!visible || displayedThisVisit || recordingRead || article.markdown.isBlank()) return
        displayedThisVisit = true
        if (article.articleType != 6 || article.uid.isBlank() || isAuthor(article.uid)) {
            refreshActivity()
            return
        }
        recordingRead = true
        scope.launch {
            try {
                articleRead { ArticlePages.recordDisplayed(owner, id) }
                refreshActivity()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                displayedThisVisit = false
                if (visible) actionError = "长篇阅读登记未确认：${e.articleError()}"
            } finally {
                recordingRead = false
            }
        }
    }
    fun showReader(active: Boolean = true) {
        if (visible == active) {
            if (active && streamError != null) retry()
            return
        }
        visible = active
        if (active) displayedThisVisit = false
        job?.cancel()
        retryJob?.cancel()
        loading = false
        stream.stop()
        if (!active) return
        attach()
        checkPending()
        refresh()
        refreshHeat()
    }
    fun pluginContext(): org.json.JSONObject = org.json.JSONObject().put("scene", "article").put("articleId", id).put("title", detail?.title.orEmpty()).put("url", "https://fishpi.cn/article/$id")
    fun attach() {
        stream.start(scope, owner) { frame ->
            when (frame.optString("type")) {
                "articleChanged" -> if (frame.optString("articleId", id) == id) refresh()
                "reconnecting" -> streamError = null
                "failed", "ended" -> { streamError = "实时更新已断开"; retry() }
            }
        }
        stream.refresh()
    }
    private fun retry() {
        if (retryJob?.isActive == true) return
        retryJob = scope.launch {
            delay(5_000)
            if (visible) attach()
        }
    }
    fun refreshHeat() {
        scope.launch {
            try { heat = articleRead { ArticlePages.heat(owner, id) }.optInt("heat"); heatError = null }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { heatError = e.articleError() }
        }
    }
    fun sort() {
        if (busy || loading) return
        refreshComments(!oldest)
    }
    fun more() {
        if (loading || busy || !hasMore) return
        val next = page + 1
        loading = true
        job = scope.launch {
            try {
                val r = articleRead { fetchComments(next) }
                comments = (comments + r.rows().map { it.readingComment() }.filter(::isReadable)).distinctBy { it.id }
                page = next
                hasMore = r.optBoolean("more")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                actionError = e.articleError()
            } finally {
                if (coroutineContext[Job]?.isActive == true) loading = false
            }
        }
    }
    fun refresh() {
        val order = oldest
        job?.cancel()
        loading = true
        error = null
        actionError = null
        job = scope.launch {
            try {
                detail = articleRead { ArticlePages.detail(owner, id) }.readingArticle()
                refreshHeat()
                replaceComments(order)
                streamError = null
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.articleError()
            } finally {
                if (coroutineContext[Job]?.isActive == true) loading = false
            }
        }
    }
    private suspend fun replaceComments(order: Boolean) {
        val r = articleRead { fetchComments(1, order) }
        val rows = r.rows().map { it.readingComment() }.filter(::isReadable).distinctBy { it.id }
        val more = r.getBoolean("more")
        val targetId = featuredId?.takeIf { discussion.anchor.isBlank() }
        var problem: String? = null
        val selected = targetId?.let { commentId ->
            rows.firstOrNull { it.id == commentId } ?: try {
                articleRead { ArticlePages.locateComment(owner, id, commentId) }
                    .optJSONObject("comment")?.readingComment()?.takeIf { it.id == commentId && isReadable(it) }
                    .also { if (it == null) problem = "这条热评已变化或不可见" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "未能定位热评：${e.articleError()}"
                null
            }
        }
        featuredError = problem
        comments = if (selected == null) rows else listOf(selected) + rows.filterNot { it.id == selected.id }
        page = 1
        oldest = order
        hasMore = more
    }
    private fun refreshComments(order: Boolean) {
        job?.cancel()
        loading = true
        job = scope.launch {
            try {
                replaceComments(order)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                actionError = e.articleError()
            } finally {
                if (coroutineContext[Job]?.isActive == true) loading = false
            }
        }
    }
    fun react(value: String) {
        val menu = discussion.reaction ?: return
        val comment = menu.comment
        if (comment && comments.none { it.id == menu.id }) return
        discussion.closeReaction()
        write("react:${menu.id}:$comment:$value") { key ->
            articleRead { ArticlePages.setReaction(owner, menu.id, comment, value, key) }
            ""
        }
    }
    data class ThanksQuote(val targetId: String, val comment: Boolean, val available: Boolean, val cost: Long)
    suspend fun quote(target: ReadingComment?): ThanksQuote {
        val targetId = target?.id ?: id
        val result = articleRead { ArticlePages.thanksQuote(owner, targetId, target != null) }
        val cost = result.getLong("cost")
        require(cost >= 0)
        return ThanksQuote(targetId, target != null, result.getBoolean("available"), cost)
    }
    fun canThank(target: ReadingComment?, quote: ThanksQuote?): Boolean {
        if (!visible || error != null || quote == null || !quote.available || quote.targetId != (target?.id ?: id) || quote.comment != (target != null)) return false
        return if (target == null) detail?.let { !it.thanked && !isAuthor(it.uid) } == true
        else comments.any { it.id == target.id && it.thanked != true && !isAuthor(it.uid) }
    }
    fun act(action: ArticleInteraction, target: ReadingComment? = null, quote: ThanksQuote? = null) {
        if (!canAct) return
        if (target != null && comments.none { it.id == target.id }) return
        when (action) {
            ArticleInteraction.Like, ArticleInteraction.Dislike -> {
                val current = (if (target == null) detail?.voteState else target.voteState) ?: 0
                val direction = if (action == ArticleInteraction.Like) 1 else -1
                val wanted = if (current == direction) 0 else direction
                val comment = target != null
                val targetId = target?.id ?: id
                write("vote:$targetId:$comment:$wanted") { key ->
                    articleRead { ArticlePages.vote(owner, targetId, comment, wanted, key) }
                    if (wanted != 0) refreshActivity()
                    ""
                }
            }
            ArticleInteraction.Collect -> write("collect:$id:${detail?.following != true}") { key ->
                articleRead { ArticlePages.collection(owner, id, detail?.following != true, key) }
                ""
            }
            ArticleInteraction.Watch -> {
                if (detail?.watching == true) return
                write("subscription:$id") { key ->
                    articleRead { ArticlePages.subscription(owner, id, true, key) }
                    ""
                }
            }
            ArticleInteraction.Thank -> {
                if (!canThank(target, quote)) return
                write("thank:${target?.id ?: id}:${target != null}") { key ->
                    if (this.quote(target) != quote || !canThank(target, quote)) return@write "感谢条件或费用已变化，请重新确认"
                    articleRead { ArticlePages.confirmThanks(owner, target?.id ?: id, target != null, key) }
                    refreshActivity()
                    ""
                }
            }
            ArticleInteraction.Reward -> {
                val current = detail ?: return
                if (current.rewarded || current.rewardPoint <= 0 || isAuthor(current.uid)) return
                write("reward:${current.rewarded}") { key ->
                    articleRead { ArticlePages.confirmReward(owner, id, key) }
                    refreshActivity()
                    ""
                }
            }
        }
    }
    fun checkPending() {
        if (checking || busy) return
        checking = true
        scope.launch {
            try {
                pending = journal.pending()
                review = pending?.let { request ->
                    val record = JSONObject(request.body)
                    buildString {
                        appendLine(if (record.getBoolean("anonymous")) "匿名评论" else "署名评论")
                        if (record.getBoolean("private")) appendLine("仅楼主可见")
                        if (record.getString("parent").isNotBlank()) appendLine("回复评论：${record.getString("parent")}")
                        if (record.getString("anchor").isNotBlank()) appendLine("段落：${record.getString("anchor")}")
                        append(record.getString("body"))
                    }
                }
                reviewFailed = false
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { reviewFailed = true }
            finally { checking = false }
        }
    }
    fun send() {
        if (!canWrite) return
        val body = try { draft.resolved() } catch (e: Exception) { actionError = e.message; return }
        if (body.isBlank()) return
        val record = JSONObject().put("body", body).put("parent", reply?.id.orEmpty()).put("anchor", discussion.anchor)
            .put("anonymous", anonymous).put("private", privateBody)
        sendComment(Submission(record.toString()), false)
    }
    fun stopTracking(key: String?) {
        val request = pending?.takeIf { it.key == key } ?: return
        if (busy || checking) return
        checking = true
        scope.launch {
            try {
                journal.stopTracking(request)
                pending = null
                review = null
                message = "已结束本机核对，未再次发送。"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { actionError = "未能结束核对，请检查存储或等待提交完成。" }
            finally { checking = false }
        }
    }
    fun replayComment() {
        if (canAct && !checking && !reviewFailed) pending?.let { sendComment(it, true) }
    }
    private fun sendComment(request: Submission, replay: Boolean) {
        busy = true
        actionError = null
        scope.launch {
            try {
                val data = JSONObject(request.body)
                journal.execute(request, replay) {
                    val receipt = articleRead {
                        ArticlePages.postComment(owner, id, data.getString("parent"), data.getString("anchor"),
                            data.getBoolean("anonymous"), data.getBoolean("private"), data.getString("body"), request.key)
                    }
                    check(receipt.getString("id").let { it.isNotBlank() && it != "null" })
                }
                pending = null
                review = null
                if (!replay || runCatching { draft.resolved() }.getOrNull() == data.getString("body")) {
                    draft.reset()
                    reply = null
                }
                sent += 1
                message = "评论已发送"
                if (!data.optBoolean("anonymous") && !detail?.uid.isNullOrBlank()) refreshActivity()
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                actionError = e.articleError()
                busy = false
                checkPending()
            } finally {
                busy = false
            }
        }
    }
    fun consumeSent() { sent = 0 }
    fun close() {
        showReader(false)
        scope.cancel()
        stream.stop()
        draft.reset()
    }
    private fun fetchComments(n: Int, order: Boolean = oldest): String = if (discussion.anchor.isNotBlank()) {
        ArticlePages.paragraphComments(owner, id, discussion.anchor, n, order)
    } else {
        ArticlePages.comments(owner, id, n, order)
    }
    private fun write(fingerprint: String, action: suspend (String) -> String) {
        if (busy) return
        busy = true
        actionError = null
        message = null
        val key = attempt?.takeIf { it.first == fingerprint }?.second ?: UUID.randomUUID().toString().also { attempt = fingerprint to it }
        scope.launch {
            try {
                val done = action(key)
                attempt = null
                reply = null
                refresh()
                if (done.isNotBlank()) message = done
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e.uncertain()) actionError = e.articleError() + "，请刷新确认结果" else {
                    attempt = null
                    actionError = e.articleError()
                }
            } finally {
                busy = false
            }
        }
    }
}
