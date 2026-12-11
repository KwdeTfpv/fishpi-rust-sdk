package dev.fishpi.mobile.data

import dev.fishpi.mobile.realtime.ChatRoomEvent
import dev.fishpi.mobile.realtime.ChatRoomSnapshot
import org.json.JSONObject

internal class ChatRoomRealtimeClient : SessionStream(1) {
    private val ids = compareBy<ChatRoomMessage>({ it.oId.trimStart('0').length }, { it.oId.trimStart('0') })
    private val seen = LinkedHashSet<String>()
    private fun remember(key: String): Boolean {
        if (!seen.add(key)) return false
        if (seen.size > 512) seen.remove(seen.first())
        return true
    }
    fun head(old: ChatRoomSnapshot, data: JSONObject, version: Long): ChatRoomSnapshot = roster(old, data).copy(
        messages = data.streamRows { it.toChatRoomMessage() }.distinctBy { it.oId }.sortedWith(ids),
        topic = data.getString("topic"), hasMore = data.getBoolean("hasMore"), nextBefore = data.streamText("nextBefore"),
        initialized = true, version = version, refreshing = false, error = null,
    )
    fun roster(old: ChatRoomSnapshot, data: JSONObject) = old.copy(
        onlineCount = data.getInt("onlineCount"), onlineUsers = data.streamRows("onlineUsers") { ChatOnlineUser(it.getString("name"), it.getString("avatar"), it.getString("id")) },
        nodesComplete = data.getBoolean("nodesComplete"), nodesSampledAt = data.getLong("sampledAt"), moreUsers = data.getBoolean("moreUsers"),
    )
    fun event(frame: JSONObject): ChatRoomEvent? {
        val type = frame.getString("type")
        val revision = frame.streamText("revision").orEmpty()
        val id = frame.streamText("id") ?: frame.optJSONObject("message")?.getString("oId").orEmpty()
        if (!remember("$type:$id:$revision")) return null
        return when (type) {
            "message" -> ChatRoomEvent.Message(frame.getJSONObject("message").toChatRoomMessage(), frame.getBoolean("created"), revision)
            "delete" -> ChatRoomEvent.Revoke(id, revision)
            "reaction" -> {
                val r = frame.optJSONObject("state")
                ChatRoomEvent.Reaction(ChatReactionUpdate(id,r?.getJSONArray("summary").toReactionSummaryList(),r?.getString("currentUserReaction").orEmpty(),
                    targetType = r?.getString("targetType").orEmpty(), groupType = r?.getString("groupType").orEmpty(), dataJson = r?.toString().orEmpty()), revision, r == null)
            }
            "claim" -> ChatRoomEvent.RedPacketStatus(RedPacketStatusUpdate(frame.getString("packetId"),frame.getLong("count"),frame.getLong("got"),frame.getString("sender")),
                id, frame.getLong("createdAt"), frame.getString("actor"), frame.getString("actorId"))
            "barrage" -> ChatRoomEvent.Barrage(frame.getJSONObject("message").toChatRoomMessage())
            "presence" -> ChatRoomEvent.Presence(id, frame.getString("text"),frame.getString("username"),frame.streamText("avatarUrl"),
                frame.getBoolean("joined"), frame.getLong("createdAt"), frame.streamText("mountId"), frame.takeUnless { it.isNull("mountVersion") }?.getLong("mountVersion"))
            "topic" -> ChatRoomEvent.DiscussChanged(frame.getString("topic"),revision)
            else -> error("未知聊天室事件")
        }
    }
    fun apply(old: ChatRoomSnapshot, e: ChatRoomEvent): ChatRoomSnapshot = when (e) {
        is ChatRoomEvent.Message -> {
            val exists = old.messages.any { it.oId == e.message.oId }
            if (!old.initialized || !e.created && !exists) old else {
                val rows = (old.messages.filterNot { it.oId == e.message.oId } + e.message).sortedWith(ids)
                val overflow = rows.size > 50
                val head = rows.takeLast(50)
                old.copy(messages = head, hasMore = overflow || old.hasMore, nextBefore = if (overflow) head.first().oId else old.nextBefore)
            }
        }
        is ChatRoomEvent.Revoke -> old.copy(messages = old.messages.filterNot { it.oId == e.messageId })
        is ChatRoomEvent.Reaction -> old.copy(messages = old.messages.map { if (it.oId != e.update.messageId) it else it.copy(reactionsUnavailable = e.unavailable, reactionSummary = e.update.summary, currentUserReaction = e.update.actorReaction) })
        is ChatRoomEvent.RedPacketStatus -> old.copy(messages = old.messages.map { m ->
            val p = m.redPacket
            if (p == null || m.oId != e.update.messageId || e.update.got < p.got) m else {
                val finished = e.update.count > 0 && e.update.got >= e.update.count
                m.copy(redPacket = p.copy(got = e.update.got, count = e.update.count, finished = finished, openable = p.openable && !finished))
            }
        })
        is ChatRoomEvent.DiscussChanged -> old.copy(topic = e.topic)
        is ChatRoomEvent.Barrage, is ChatRoomEvent.Presence -> old
    }
}
