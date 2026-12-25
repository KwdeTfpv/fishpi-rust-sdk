package dev.fishpi.mobile.domain.privatechat

import dev.fishpi.mobile.data.DirectMessagesNative as Native
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.accountData
import dev.fishpi.mobile.data.mapObjects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val TRANSFER_ID = "1000000000086"
internal fun actionKey(): String = UUID.randomUUID().toString()
private val decimal = Regex("[1-9][0-9]{0,18}")
internal fun checkedId(id: String): String = id.also { check(decimal.matches(it)) { "无效的私信标识" } }
internal val idOrder = compareBy<String> { it.length }.thenBy { it }
internal data class Participant(val id: String, val userName: String = "", val nickname: String = "", val avatar: String = "", val available: Boolean = true, val builtin: Boolean = id == TRANSFER_ID) {
    val title get() = when { builtin -> "文件传输助手"; !available -> "不可用的用户 · $id"; else -> nickname.ifBlank { userName.ifBlank { id } } }
}
internal data class DirectMessage(val id: String, val fromId: String, val toId: String, val mine: Boolean, val time: String, val body: String, val preview: String, val available: Boolean)
internal data class Conversation(val peer: Participant, val last: DirectMessage, val unread: Long)
internal data class ConversationPage(val rows: List<Conversation>, val page: Long, val pages: Long, val total: Long)
internal data class History(val peer: Participant, val rows: List<DirectMessage>, val before: String?)
internal data class Sent(val id: String, val sentAt: String)

private fun JSONObject.participant() = Participant(checkedId(getString("id")), getString("userName"), getString("nickname"), getString("avatar"), getBoolean("available"), getBoolean("builtin"))
private fun JSONObject.message() = DirectMessage(checkedId(getString("id")), checkedId(getString("fromId")), checkedId(getString("toId")), getBoolean("fromMe"), getString("sentAt"), getString("content"), getString("preview"), getBoolean("available"))
private fun JSONObject.conversation() = Conversation(getJSONObject("peer").participant(), getJSONObject("last").message(), getLong("unread")).also { check(it.peer.id == getString("peerId")) }
private fun <T> JSONObject.rows(parse: JSONObject.() -> T): List<T> = getJSONArray("rows").mapObjects { it.parse() }
internal fun Throwable.missing() = this is AccountFailure && status == 404
internal fun Throwable.rejected() = this is AccountFailure && (
    kind == "invalid" || kind == "expired" || code == "insufficient_scope" ||
        (kind == "api" && status != null && status in 400..499 && status != 408 && status != 425)
    )
internal fun Throwable.label(): String = when (this) {
    is AccountFailure -> when {
        status == 429 -> retryAfter?.let { "请求过于频繁，${it} 秒后再试" } ?: "请求过于频繁，请稍后再试"
        status == 403 || code == "insufficient_scope" -> "没有操作权限，请检查账号授权"
        kind == "expired" || status == 401 -> "登录已失效，请重新登录"
        status == 404 -> "资源不存在或不可用"
        status == 409 -> "请求与当前状态冲突"
        status == 422 || kind == "invalid" -> "请求参数不符合服务要求"
        kind == "network" -> "没有收到服务器确认，请检查网络"
        kind == "storage" -> "无法安全读写账号凭据"
        else -> "服务请求未完成${status?.let { "（HTTP $it）" }.orEmpty()}"
    }
    is IllegalStateException -> message ?: "私信状态无效"
    else -> "私信响应无效，请重新读取"
}

internal class ConversationApi(private val handle: Long) {
    private suspend fun call(block: (Long) -> String): JSONObject = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            val request = Native.reserve()
            if (request == 0L) { cont.resumeWithException(AccountFailure("invalid", detail = "无法分配私信请求")); return@suspendCancellableCoroutine }
            cont.invokeOnCancellation { Native.finish(request) }
            try { if (cont.isActive) cont.resume(accountData(block(request))) }
            catch (e: Exception) { if (cont.isActive) cont.resumeWithException(e) }
            finally { Native.finish(request) }
        }
    }
    suspend fun resolve(target: String): Participant = if (target.startsWith("id:")) Participant(checkedId(target.removePrefix("id:"))) else call { Native.profile(handle, it, target) }.participant()
    suspend fun list(page: Long) = call { Native.list(handle, it, page) }.run {
        check(getLong("page") == page) { "会话页码不匹配" }; ConversationPage(rows { conversation() }, page, getLong("pageCount"), getLong("total"))
    }
    suspend fun overview(id: String) = call { Native.conversation(handle, it, id) }.conversation().also { check(it.peer.id == id) }
    suspend fun unread() = call { Native.unread(handle, it) }.getLong("count")
    suspend fun history(id: String, before: String?): History = call { Native.history(handle, it, id, before) }.run {
        val peer = getJSONObject("peer").participant(); check(peer.id == id && getString("peerId") == id)
        val rows = rows { message() }; check(rows.zipWithNext().all { (a,b) -> idOrder.compare(a.id,b.id) < 0 }) { "私信历史顺序无效" }
        check(before == null || rows.all { idOrder.compare(it.id, before) < 0 }) { "服务器返回了重复的历史页" }
        check(rows.all { (if (it.mine) it.toId else it.fromId) == id }) { "私信收发双方不匹配" }
        val next = if (getBoolean("more")) checkedId(getString("before")).also { check(it == rows.firstOrNull()?.id) { "历史游标未推进" } } else null
        History(peer, rows, next)
    }
    suspend fun detail(peer: String, id: String) = call { Native.message(handle, it, id) }.run {
        check(getString("peerId") == peer); getJSONObject("row").message().also { check(it.id == id) }
    }
    suspend fun send(peer: String, key: String, content: String) = call { Native.send(handle, it, peer, key, content) }.run {
        val time = get("sentAt") as String
        val format = java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", java.util.Locale.ROOT)
            .withResolverStyle(java.time.format.ResolverStyle.STRICT)
        check(get("peerId") == peer && time.length == 19 && java.time.LocalDateTime.parse(time, format).year > 0) { "发送回执无效" }
        Sent(checkedId(get("id") as String), time)
    }
    suspend fun withdraw(peer: String, id: String, key: String) { call { Native.withdraw(handle, it, id, key) }.run {
        check(getString("peerId") == peer && getString("id") == id && getBoolean("removed")) { "服务器未确认撤回" }
    } }
    suspend fun markRead(peer: String?, key: String) = call { Native.markRead(handle, it, peer, key) }.getLong("changed")
}
