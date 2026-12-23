package dev.fishpi.mobile.domain.article

import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.accountData
import dev.fishpi.mobile.data.mapObjects
import dev.fishpi.mobile.utils.MarkdownMediaType
import dev.fishpi.mobile.utils.extractImageTokens
import dev.fishpi.mobile.utils.extractMarkdownAndPlainUrls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

internal suspend fun articleRead(call: () -> String): JSONObject = withContext(Dispatchers.IO) { accountData(call()) }
internal fun JSONObject.nullBool(k: String) = if (isNull(k)) null else getBoolean(k)
internal fun JSONObject.rows(): List<JSONObject> = getJSONArray("rows").mapObjects { it }
internal fun articleTime(ms: Long) = if (ms <= 0) "" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
internal fun Exception.uncertain(): Boolean = this !is AccountFailure || kind !in setOf("invalid", "expired", "api") || (status ?: 0) >= 500 || status == 408 || status == 409 || code == "idempotency_conflict"
internal fun Exception.articleError(): String = if (this is AccountFailure) when {
    status == 429 -> retryAfter?.let { "请求过于频繁，请在 $it 秒后重试" } ?: "请求过于频繁，请稍后重试"
    code == "insufficient_points" -> "积分不足"
    status == 403 || code == "insufficient_scope" -> "当前账号没有此权限"
    kind == "expired" || status == 401 -> "当前会话已失效，请重新登录"
    status == 404 -> "内容已删除或对当前账号不可见"
    kind == "invalid" || status == 400 || status == 422 -> "请求不符合服务端要求，请检查输入和当前状态"
    kind == "protocol" -> "服务返回了无法验证的数据"
    status == 409 -> "操作与服务端记录冲突"
    kind == "network" -> "未收到网络回执"
    else -> "服务未能确认此请求"
} else "无法验证响应或完成操作"

internal data class ReadingComment(
    val id: String,
    val uid: String,
    val author: String,
    val displayName: String,
    val userName: String,
    val time: String,
    val content: String?,
    val imageUrls: List<String>,
    val linkUrls: List<String>,
    val goodCount: Long?,
    val badCount: Long?,
    val thankCount: Long?,
    val voteState: Int?,
    val thanked: Boolean?,
    val replyId: String,
    val avatar: String,
    val contentHtml: String = "",
)

internal data class ReadingArticle(
    val id: String,
    val title: String,
    val uid: String,
    val author: String,
    val authorUserName: String,
    val avatar: String,
    val time: String,
    val tags: String,
    val markdown: String,
    val imageUrls: List<String>,
    val linkUrls: List<String>,
    val thought: Boolean,
    val goodCount: Long,
    val badCount: Long,
    val thankCount: Long,
    val collectCount: Long,
    val commentCount: Long,
    val following: Boolean,
    val watching: Boolean,
    val thanked: Boolean,
    val rewarded: Boolean,
    val rewardedCount: Long,
    val rewardPoint: Long,
    val rewardContent: String,
    val voteState: Int,
    val commentable: Boolean,
    val statement: Int,
    val offer: Long?,
    val accepted: Boolean,
    val contentHtml: String = "",
    val rewardContentHtml: String = "",
)

private fun markdownImages(source: String): List<String> = source.extractImageTokens().filter { it.type == MarkdownMediaType.Image }.map { it.url }
private fun markdownLinks(source: String, images: List<String>): List<String> = source.extractMarkdownAndPlainUrls().filterNot { it in images }

internal fun JSONObject.readingArticle(): ReadingArticle {
    val a = getJSONObject("author")
    val v = optJSONObject("vote")
    val t = optJSONObject("thanks")
    val q = optJSONObject("qna")
    val content = getString("content")
    val images = markdownImages(content)
    return ReadingArticle(
        getString("id"), getString("title"), a.getString("uid"), a.getString("label"), a.getString("name"), a.getString("avatar"),
        articleTime(getLong("createdAt")), getString("tags"), content, images, markdownLinks(content, images), getBoolean("thought"),
        v?.getLong("up") ?: 0, v?.getLong("down") ?: 0, t?.getLong("count") ?: 0, 0, getLong("comments"),
        optBoolean("collected") ?: false, optBoolean("subscribed") ?: false, t?.optBoolean("selected") ?: false,
        getBoolean("rewarded"), 0, getLong("rewardPoint"), getString("rewardContent"), v?.optInt("value") ?: 0,
        optBoolean("commentable") ?: false, optInt("statement") ?: 0, q?.getLong("offer"), q?.optBoolean("accepted") ?: false,
        if (isNull("contentHtml")) "" else optString("contentHtml"),
        if (isNull("rewardContentHtml")) "" else optString("rewardContentHtml"),
    )
}

internal fun JSONObject.readingComment(): ReadingComment {
    val a = getJSONObject("author")
    val v = optJSONObject("vote")
    val t = optJSONObject("thanks")
    val content = if (isNull("content")) null else getString("content")
    val images = markdownImages(content.orEmpty())
    return ReadingComment(
        getString("id"), a.getString("uid"), a.getString("label"), "", a.getString("name"), articleTime(getLong("createdAt")),
        content, images, markdownLinks(content.orEmpty(), images), v?.getLong("up"), v?.getLong("down"), t?.getLong("count"),
        v?.optInt("value"), t?.optBoolean("selected"), if (isNull("parent")) "" else getString("parent"), a.getString("avatar"),
        if (isNull("contentHtml")) "" else optString("contentHtml"),
    )
}
