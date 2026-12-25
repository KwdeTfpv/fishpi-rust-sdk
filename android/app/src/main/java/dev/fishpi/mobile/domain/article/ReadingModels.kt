package dev.fishpi.mobile.domain.article

import dev.fishpi.mobile.utils.MarkdownMediaType
import dev.fishpi.mobile.utils.extractImageTokens
import dev.fishpi.mobile.utils.extractMarkdownAndPlainUrls
import org.json.JSONObject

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
    val articleType: Int,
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
        optBoolean("collected"), optBoolean("subscribed"), t?.optBoolean("selected") ?: false,
        getBoolean("rewarded"), 0, getLong("rewardPoint"), getString("rewardContent"), v?.optInt("value") ?: 0,
        optBoolean("commentable"), optInt("statement"), q?.getLong("offer"), q?.optBoolean("accepted") ?: false, getInt("type"),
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
