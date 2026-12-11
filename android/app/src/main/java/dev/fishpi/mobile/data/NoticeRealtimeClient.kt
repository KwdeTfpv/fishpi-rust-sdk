package dev.fishpi.mobile.data

import dev.fishpi.mobile.realtime.RealtimeStatus
import org.json.JSONObject

internal data class StreamNotice(
    val id: String, val category: String, val type: Long, val title: String, val description: String,
    val descriptionHtml: String, val createdAt: Long, val read: Boolean, val actor: String?,
    val articleId: String?, val url: String?, val available: Boolean,
)
internal fun JSONObject.toStreamNotice() = StreamNotice(getString("id"), getString("category"), getLong("type"),
    getString("title"), getString("description"), getString("descriptionHtml"), getLong("createdAt"), getBoolean("read"),
    streamText("actor"), streamText("articleId"), streamText("url"), getBoolean("available"))
internal data class NoticeStreamSnapshot(
    val unread: Long, val categories: Map<String, Long>, val rows: List<StreamNotice>, val pageCount: Long,
    val total: Long, val version: Long,
)
internal data class NoticeStreamState(
    val snapshot: NoticeStreamSnapshot? = null, val refreshing: Boolean = false,
    val status: RealtimeStatus = RealtimeStatus.Disconnected, val error: String? = null,
)
internal class NoticeRealtimeClient : SessionStream(3) {
    fun snapshot(frame: JSONObject, version: Long): NoticeStreamSnapshot {
        val data = frame.getJSONObject("data"); val cats = data.getJSONObject("categories")
        return NoticeStreamSnapshot(data.getLong("unread"), cats.keys().asSequence().associateWith(cats::getLong),
            data.streamRows { it.toStreamNotice() }, data.getLong("pageCount"), data.getLong("total"), version)
    }
}
