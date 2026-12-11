package dev.fishpi.mobile.data

import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.accountData
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object MediaLibraryNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun openUpload(handle: Long, id: Long): String
    external fun upload(handle: Long, id: Long, input: RandomAccessFile, size: Long, name: String, mime: String): String
    external fun uploadProgress(handle: Long, id: Long): Int
    external fun closeUpload(handle: Long, id: Long)
    external fun groups(handle: Long, page: Long): String
    external fun items(handle: Long, group: String, page: Long): String
    external fun saveGroup(handle: Long, group: String?, name: String, sort: Int, key: String): String
    external fun deleteGroup(handle: Long, group: String, key: String): String
    external fun addImage(handle: Long, group: String?, url: String, key: String): String
    external fun copyItem(handle: Long, group: String, emoji: String, name: String, key: String): String
    external fun saveItem(handle: Long, group: String, item: String, name: String, sort: Int, key: String): String
    external fun removeItem(handle: Long, group: String, item: String, all: Boolean, key: String): String
    external fun share(handle: Long, group: String, key: String): String
    external fun importShared(handle: Long, code: String, key: String): String
    external fun migrate(handle: Long, key: String): String
    external fun emotionSelection(handle: Long): String
    external fun replaceEmotions(handle: Long, aliases: String, key: String): String
}

internal data class EmotionSelection(val groups: List<List<String>>, val defaults: List<String>, val selected: List<String>)
private fun JSONArray.strings() = List(length()) { getString(it) }

internal class MediaEmojiRepository(private val handle: Long) {
    private val api = MediaLibraryNative
    private suspend fun read(block: () -> String) = withContext(Dispatchers.IO) { accountData(block()) }
    private suspend fun <T> pages(load: (Long) -> String, convert: (JSONObject) -> T): List<T> = withContext(Dispatchers.IO) {
        val results = ArrayList<T>()
        val seen = HashSet<String>()
        var p = 1L
        var total = -1L
        var pages = -1L
        do {
            currentCoroutineContext().ensureActive()
            val r = accountData(load(p))
            if (p == 1L) { total = r.getLong("total"); pages = r.getLong("pages") }
            if (r.getLong("total") != total || r.getLong("pages") != pages || pages < 0 || total < 0) throw AccountFailure("changed")
            val rows = r.getJSONArray("list")
            repeat(rows.length()) { index ->
                val row = rows.getJSONObject(index)
                if (!seen.add(row.getString("id"))) throw AccountFailure("changed")
                results.add(convert(row))
            }
            p++
        } while (p <= pages)
        if (results.size.toLong() != total) throw AccountFailure("changed")
        results
    }
    suspend fun groups() = pages({ api.groups(handle, it) }) {
        EmojiGroupView(it.getString("id"), it.getString("name"), it.getBoolean("all"), it.getLong("sort"))
    }
    suspend fun items(group: String) = pages({ api.items(handle, group, it) }) {
        EmojiItemView(it.getString("id"), it.getString("emojiId"), group, it.getString("name"), it.getString("url"), it.getLong("sort"))
    }
    suspend fun saveGroup(group: String?, name: String, sort: Int, key: String) = read { api.saveGroup(handle, group, name, sort, key) }
    suspend fun deleteGroup(group: String, key: String) = read { api.deleteGroup(handle, group, key) }
    suspend fun register(url: String, key: String) = addImage(null, url, key)
    suspend fun addImage(group: String?, url: String, key: String) = read { api.addImage(handle, group, url, key) }
    suspend fun copy(group: String, item: EmojiItemView, key: String) = read { api.copyItem(handle, group, item.emojiId, item.name, key) }
    suspend fun saveItem(item: EmojiItemView, name: String, sort: Int, key: String) = read { api.saveItem(handle, item.groupId, item.id, name, sort, key) }
    suspend fun remove(group: EmojiGroupView, item: EmojiItemView, key: String) = read { api.removeItem(handle, group.id, item.id, group.isDefault, key) }
    suspend fun share(group: String, key: String) = read { api.share(handle, group, key) }
    suspend fun importShared(code: String, key: String) = read { api.importShared(handle, code, key) }
    suspend fun migrate(key: String) = read { api.migrate(handle, key) }
    suspend fun replaceEmotions(aliases: List<String>, key: String): List<String> =
        read { api.replaceEmotions(handle, JSONArray(aliases).toString(), key) }.getJSONArray("selected").strings()
}

internal fun mediaFailure(e: Exception): String = when {
    e !is AccountFailure -> "服务响应无效或暂不可用"
    e.kind == "changed" -> "加载期间表情库发生变化，请刷新"
    e.kind == "expired" || e.status == 401 -> "会话已失效，请重新登录"
    e.code == "insufficient_scope" || e.status == 403 -> "此账号没有所需权限"
    e.status == 429 -> e.retryAfter?.let { "请求过于频繁，请在 $it 秒后重试" } ?: "请求过于频繁，请稍后重试"
    e.status == 409 -> "分组或表情状态冲突，请刷新核对"
    e.status == 404 -> "目标已不存在，请刷新"
    e.kind == "invalid" || e.status == 422 || e.status == 400 -> "分组、图片或输入内容不符合要求"
    else -> "未收到有效回执，请核对服务器状态"
}
