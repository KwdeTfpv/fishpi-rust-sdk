package dev.fishpi.mobile.data

import android.content.Context
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.AccountRepository
import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

internal object HomeFeedNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun checkin(handle: Long): String
    external fun yesterdayReward(handle: Long): String
    external fun claimReward(handle: Long, date: Int, key: String): String
    external fun recentArticles(handle: Long, page: Int): String
    external fun timeline(handle: Long, page: Int): String
    external fun authorTimeline(handle: Long, name: String, page: Int): String
    external fun publish(handle: Long, key: String, content: String): String
    external fun hotComment(handle: Long, page: Int): String
}

internal data class CheckinInfo(val checkedIn: Boolean, val liveness: Double, val threshold: Long, val streak: Long)
internal data class RewardInfo(val date: Int, val amount: Long, val claimed: Boolean, val claimable: Boolean)
internal data class RewardReceipt(val date: Int, val amount: Long, val claimed: Boolean)
internal data class HomeArticleRow(val id: String, val title: String, val author: String, val anonymous: Boolean, val tags: String, val preview: String, val nickname: String, val avatar: String, val createdAt: Long, val comments: Long, val views: Long, val pinned: Boolean?, val perfect: Boolean?)
internal data class HotCommentPage(val rows: List<HotCommentRow>, val page: Int, val hasMore: Boolean, val partial: Boolean)
internal data class HotCommentRow(val articleId: String, val articleTitle: String, val commentId: String, val author: String, val nickname: String, val avatar: String, val content: String, val createdAt: Long, val upCount: Long)
internal data class MoonRow(val id: String, val authorId: String, val author: String, val nickname: String, val avatar: String, val source: String, val html: String, val createdAt: Long, val updatedAt: Long)
internal data class HomeFeedPage<T>(val rows: List<T>, val page: Int, val hasMore: Boolean)

private fun JSONObject.moon() = MoonRow(getString("id"), getString("authorId"), getString("author"), getString("nickname"), getString("avatar"), getString("content"), getString("html"), getLong("createdAt"), getLong("updatedAt"))
private fun JSONObject.flag(name: String) = if (isNull(name)) null else getBoolean(name)
internal inline fun <T> JSONObject.page(parse: (JSONObject) -> T): HomeFeedPage<T> =
    HomeFeedPage(getJSONArray("rows").mapObjects(parse), getInt("page"), getBoolean("hasMore"))

internal class HomeFeedAccount(private val handle: Long) {
    suspend fun checkin() = withContext(Dispatchers.IO) {
        accountData(HomeFeedNative.checkin(handle)).run { CheckinInfo(getBoolean("checkedIn"), getDouble("liveness"), getLong("threshold"), getLong("streak")) }
    }
    suspend fun reward() = withContext(Dispatchers.IO) {
        accountData(HomeFeedNative.yesterdayReward(handle)).run { RewardInfo(getInt("date"), getLong("amount"), getBoolean("claimed"), getBoolean("claimable")) }
    }
    suspend fun claim(intent: RewardIntent) = withContext(Dispatchers.IO) {
        accountData(HomeFeedNative.claimReward(handle, intent.date, intent.key)).run { RewardReceipt(getInt("date"), getLong("amount"), getBoolean("claimed")) }
    }
    suspend fun articles(page: Int) = withContext(Dispatchers.IO) {
        accountData(HomeFeedNative.recentArticles(handle, page)).page { r -> r.run {
            HomeArticleRow(getString("id"), getString("title"), getString("author"), getBoolean("anonymous"), getString("tags"), getString("preview"), getString("nickname"), getString("avatar"), getLong("createdAt"), getLong("comments"), getLong("views"), flag("stickActive"), flag("perfect"))
        } }
    }
    suspend fun hotComments(page: Int) = withContext(Dispatchers.IO) {
        val result = accountData(HomeFeedNative.hotComment(handle, page))
        val rows = result.getJSONArray("rows").mapObjects { r -> r.run {
            HotCommentRow(getString("articleId"), getString("articleTitle"), getString("commentId"), getString("author"), getString("nickname"), getString("avatar"), getString("content"), getLong("createdAt"), getLong("upCount"))
        } }
        HotCommentPage(rows, result.getInt("page"), result.getBoolean("hasMore"), result.getBoolean("partial"))
    }
    suspend fun timeline(page: Int) = withContext(Dispatchers.IO) { accountData(HomeFeedNative.timeline(handle, page)).page { it.moon() } }
    suspend fun authorTimeline(author: String, page: Int) = withContext(Dispatchers.IO) { accountData(HomeFeedNative.authorTimeline(handle, author, page)).page { it.moon() } }
    suspend fun publish(intent: PublicationIntent) = withContext(Dispatchers.IO) { accountData(HomeFeedNative.publish(handle, intent.key, intent.content)).moon() }
}

internal data class RewardIntent(val date: Int, val key: String = UUID.randomUUID().toString())
internal data class PublicationIntent(val content: String, val key: String = UUID.randomUUID().toString())

internal class HomeFeedReviews(context: Context, private val handle: Long) {
    private val accounts = AccountRepository.get(context).accounts
    private val owner = accounts.value.current?.takeIf { it.handle == handle }?.user?.userId
    private val prefs = context.getSharedPreferences(Name, Context.MODE_PRIVATE)
    fun owns(userId: String): Boolean = userId.isNotBlank() && userId == owner
    private fun record(kind: String): String {
        if (owner.isNullOrBlank() || accounts.value.current?.handle != handle) throw AccountFailure("expired")
        return "$kind:$owner"
    }
    private suspend fun read(kind: String): JSONObject? = withContext(Dispatchers.IO) {
        synchronized(lock) { prefs.getString(record(kind), null)?.let(::JSONObject) }
    }
    private fun pendingRewards(): Map<Int, RewardIntent> {
        val value = prefs.getString(record("reward"), null)?.let(::JSONObject) ?: return emptyMap()
        if (value.has("date")) {
            val old = RewardIntent(value.getInt("date"), value.getString("key"))
            return mapOf(old.date to old)
        }
        return value.keys().asSequence().associate { it.toInt() to RewardIntent(it.toInt(), value.getString(it)) }
    }
    suspend fun rewards() = withContext(Dispatchers.IO) { synchronized(lock) { pendingRewards() } }
    private suspend fun update(intent: RewardIntent, finished: Boolean) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val entries = pendingRewards().toMutableMap()
            if (finished) entries.remove(intent.date, intent) else {
                check(intent.date !in entries)
                entries[intent.date] = intent
            }
            val value = JSONObject()
            entries.forEach { (date, entry) -> value.put(date.toString(), entry.key) }
            check(prefs.edit().putString(record("reward"), value.toString()).commit())
        }
    }
    suspend fun publication() = read("publication")?.let { PublicationIntent(it.getString("content"), it.getString("key")) }
    suspend fun save(intent: RewardIntent) = update(intent, false)
    suspend fun save(intent: PublicationIntent) = save("publication", JSONObject().put("content", intent.content).put("key", intent.key))
    private suspend fun save(kind: String, value: JSONObject) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val id = record(kind)
            if (prefs.contains(id)) throw IOException("已有待核对操作")
            if (!prefs.edit().putString(id, value.toString()).commit()) throw IOException("无法保存核对记录")
        }
    }
    suspend fun finish(intent: RewardIntent) = update(intent, true)
    suspend fun finish(intent: PublicationIntent) = clear("publication", intent.key)
    private suspend fun clear(kind: String, key: String) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val id = record(kind)
            if (prefs.getString(id, null)?.let(::JSONObject)?.getString("key") == key && !prefs.edit().remove(id).commit()) throw IOException("无法清除核对记录")
        }
    }
    companion object {
        private const val Name = "fishpi-home-feed-reviews"
        private val lock = Any()
        fun forget(context: Context, userId: String) = synchronized(lock) {
            SubmissionJournal.forget(context, userId)
            if (!context.getSharedPreferences(Name, Context.MODE_PRIVATE).edit().remove("publication:$userId").remove("reward:$userId").commit()) throw IOException("无法移除本机核对记录")
        }
    }
}

internal fun Exception.isHomeFeedRejection(): Boolean = this is AccountFailure && (
    code != "logout_in_progress" && (kind == "invalid" || code == "insufficient_scope" || (status != null && status in 400..499 && status != 408))
)
internal fun homeFeedError(e: Exception, fallback: String): String {
    val a = e as? AccountFailure ?: return fallback
    return when {
        a.code == "insufficient_scope" -> "会话缺少权限，请重新登录并确认授权。"
        a.status == 401 || a.kind == "expired" -> "会话已失效，请重新登录。"
        a.status == 403 -> "服务拒绝了此操作，请检查账号权限。"
        a.status == 429 -> a.retryAfter?.let { "请求过于频繁，请在 $it 秒后重试。" } ?: "请求过于频繁，请稍后重试。"
        a.kind == "network" -> "网络请求未获确认，请检查连接。"
        a.kind == "protocol" -> "服务响应不符合协议。"
        a.kind == "storage" -> "账号存储不可用，请检查设备状态。"
        a.status != null -> "$fallback（HTTP ${a.status}）"
        else -> fallback
    }
}
