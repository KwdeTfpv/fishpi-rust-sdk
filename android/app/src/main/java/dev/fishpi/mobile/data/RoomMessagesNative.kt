package dev.fishpi.mobile.data

import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object RoomMessagesNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun history(handle: Long, body: String): String
    external fun context(handle: Long, body: String): String
    external fun message(handle: Long, body: String): String
    external fun mentions(handle: Long, body: String): String
    external fun balance(handle: Long, body: String): String
    external fun liveness(handle: Long, body: String): String
    external fun barragePrice(handle: Long, body: String): String
    external fun reactionChoices(handle: Long, body: String): String
    external fun reaction(handle: Long, body: String): String
    external fun withdraw(handle: Long, body: String): String
    external fun prepareMessage(handle: Long, body: String): String
    external fun prepareTopic(handle: Long, body: String): String
    external fun prepareBarrage(handle: Long, body: String): String
    external fun submit(handle: Long, body: String): String
    external fun discard(handle: Long, body: String): String
    external fun packetTypes(handle: Long, body: String): String
    external fun packetDetail(handle: Long, body: String): String
    external fun createPacket(handle: Long, body: String): String
    external fun claimPacket(handle: Long, body: String): String
}

internal suspend fun searchRoomUsers(handle: Long, prefix: String): List<ChatOnlineUser> =
    RoomMessagesNative::mentions.read(handle, roomBody("prefix" to prefix))
        .getJSONArray("list").mapObjects {
            ChatOnlineUser(
                userName = it.getString("name"),
                avatarUrl = it.optString("avatar"),
                id = it.optString("id"),
                nickname = it.optString("nickname"),
            )
        }.filter { it.userName.isNotBlank() }

internal typealias RoomCall = (Long, String) -> String
internal fun roomBody(vararg fields: Pair<String, Any?>) = JSONObject().apply { fields.forEach { (name, value) -> if (value != null) put(name, value) } }
internal suspend fun RoomCall.read(handle: Long, body: JSONObject = JSONObject()): JSONObject = withContext(Dispatchers.IO) { accountData(invoke(handle, body.toString())) }
internal fun JSONObject.roomRows(): List<ChatRoomMessage> = getJSONArray("list").mapObjects { it.toChatRoomMessage() }
internal fun Exception.roomReason(): String {
    if (this !is AccountFailure) return message ?: "聊天室请求失败"
    val detail = message
    return when {
        status == 401 -> "登录已过期，请重新登录"
        status == 404 -> "内容已不可见或已撤回"
        status == 429 -> "操作过于频繁" + (retryAfter?.let { "，请在 $it 秒后重试" } ?: "")
        code == "insufficient_points" -> "积分不足"
        detail != null && detail.isNotBlank() -> detail
        else -> code ?: kind
    }
}
internal fun Exception.roomUnknown() = this !is AccountFailure || kind in setOf("network", "storage", "internal", "protocol") ||
    code == "idempotency_conflict" || status?.let { it >= 500 || it == 408 } == true
