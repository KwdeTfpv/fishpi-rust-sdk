package dev.fishpi.mobile.data

import dev.fishpi.mobile.realtime.RealtimeStatus
import org.json.JSONObject

internal data class StreamConversation(
    val peerId: String, val userName: String, val nickname: String, val avatar: String,
    val builtin: Boolean, val available: Boolean, val lastId: String, val fromMe: Boolean,
    val messageAvailable: Boolean, val preview: String, val sentAt: String, val unread: Long,
)
internal data class ConversationStreamSnapshot(
    val unread: Long, val rows: List<StreamConversation>, val pageCount: Long, val total: Long, val version: Long,
)
internal data class ConversationStreamState(
    val snapshot: ConversationStreamSnapshot? = null, val refreshing: Boolean = false,
    val status: RealtimeStatus = RealtimeStatus.Disconnected, val error: String? = null,
)
internal class PrivateChatRealtimeClient : SessionStream(2) {
    fun snapshot(frame: JSONObject, version: Long): ConversationStreamSnapshot {
        val data = frame.getJSONObject("data")
        return ConversationStreamSnapshot(data.getLong("unread"), data.streamRows { row ->
            val peer = row.getJSONObject("peer"); val last = row.getJSONObject("last")
            val id = row.getString("peerId")
            require(id == peer.getString("id"))
            StreamConversation(id, peer.getString("userName"), peer.getString("nickname"), peer.getString("avatar"),
                peer.getBoolean("builtin"), peer.getBoolean("available"), last.getString("id"), last.getBoolean("fromMe"),
                last.getBoolean("available"), last.getString("preview"), last.getString("sentAt"), row.getLong("unread"))
        }, data.getLong("pageCount"), data.getLong("total"), version)
    }
}
