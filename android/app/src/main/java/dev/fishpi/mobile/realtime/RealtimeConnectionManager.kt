package dev.fishpi.mobile.realtime

import dev.fishpi.mobile.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import org.json.JSONObject

enum class RealtimeStatus { Connecting, Connected, Reconnecting, Failed, Disconnected }

sealed interface ChatRoomEvent {
    data class Message(val message: ChatRoomMessage, val created: Boolean, val revision: String) : ChatRoomEvent
    data class Revoke(val messageId: String, val revision: String) : ChatRoomEvent
    data class Reaction(val update: ChatReactionUpdate, val revision: String, val unavailable: Boolean) : ChatRoomEvent
    data class RedPacketStatus(val update: RedPacketStatusUpdate, val id: String, val createdAt: Long, val actor: String, val actorId: String) : ChatRoomEvent
    data class Barrage(val message: ChatRoomMessage) : ChatRoomEvent
    data class Presence(val id: String, val text: String, val username: String, val avatarUrl: String?, val joined: Boolean,
        val createdAt: Long, val mountId: String?, val mountVersion: Long?) : ChatRoomEvent
    data class DiscussChanged(val topic: String, val revision: String) : ChatRoomEvent
}

data class ChatRoomSnapshot(
    val initialized: Boolean = false, val messages: List<ChatRoomMessage> = emptyList(), val version: Long = 0,
    val topic: String = "", val hasMore: Boolean = false, val nextBefore: String? = null,
    val onlineCount: Int = 0, val onlineUsers: List<ChatOnlineUser> = emptyList(), val moreUsers: Boolean = false,
    val nodesComplete: Boolean = false, val nodesSampledAt: Long = 0,
    val status: RealtimeStatus = RealtimeStatus.Disconnected, val label: String = "聊天室未连接",
    val nodeName: String = "",
    val refreshing: Boolean = false, val error: String? = null,
)

data class RealtimeSession(val handle: Long, val username: String)
internal class RealtimeSource(val session: RealtimeSession) {
    @Volatile var revoked = false
    val room = ChatRoomRealtimeClient()
    val conversations = PrivateChatRealtimeClient()
    val notices = NoticeRealtimeClient()
}
internal sealed interface RealtimeSignal {
    data class Chat(val message: ChatRoomMessage) : RealtimeSignal
    data class Private(val row: StreamConversation) : RealtimeSignal
    data class Notice(val row: StreamNotice) : RealtimeSignal
}
internal data class SourceEvent<T>(val source: RealtimeSource, val value: T)

object RealtimeConnectionManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var source: RealtimeSource? = null
    internal fun currentSource() = source
    fun currentSession() = source?.session
    private var version = 0L
    private var visibleRoomOwner: Long? = null
    private val rooms = MutableStateFlow<SourceEvent<ChatRoomSnapshot>?>(null)
    private val inboxes = MutableStateFlow<SourceEvent<ConversationStreamState>?>(null)
    private val notices = MutableStateFlow<SourceEvent<NoticeStreamState>?>(null)
    private val events = MutableSharedFlow<SourceEvent<ChatRoomEvent>>(extraBufferCapacity = 64)
    private val deliveries = MutableSharedFlow<SourceEvent<RealtimeSignal>>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val signals = deliveries.asSharedFlow()

    private fun active(s: RealtimeSource) = source === s && !s.revoked
    private fun <T> Flow<SourceEvent<T>?>.forOwner(handle: Long, empty: T) = map { item ->
        item?.takeIf { it.source.session.handle == handle && active(it.source) }?.value ?: empty
    }.distinctUntilChanged()
    fun roomState(sessionHandle: Long): Flow<ChatRoomSnapshot> = rooms.forOwner(sessionHandle, ChatRoomSnapshot())
    fun chatEvents(sessionHandle: Long): Flow<ChatRoomEvent> = events.mapNotNull { item ->
        item.value.takeIf { item.source.session.handle == sessionHandle && active(item.source) }
    }
    internal fun conversationsState(sessionHandle: Long): Flow<ConversationStreamState> = inboxes.forOwner(sessionHandle, ConversationStreamState())
    internal fun noticeState(sessionHandle: Long): Flow<NoticeStreamState> = notices.forOwner(sessionHandle, NoticeStreamState())

    @Synchronized fun start(next: RealtimeSession) {
        val previous = source
        if (previous != null && previous.session == next && !previous.revoked) {
            if (!previous.room.running()) startRoom(previous)
            if (!previous.conversations.running()) startInbox(previous)
            if (!previous.notices.running()) startNotices(previous)
            return
        }
        stop()
        val s = RealtimeSource(next)
        source = s
        startRoom(s); startInbox(s); startNotices(s)
    }
    @Synchronized fun stop() {
        val old = source
        source = null
        visibleRoomOwner = null
        old?.let { it.revoked = true; it.room.stop(); it.conversations.stop(); it.notices.stop() }
        rooms.value = null; inboxes.value = null; notices.value = null
    }
    @Synchronized fun restart() {
        val next = source?.takeUnless { it.revoked }?.session ?: return
        stop(); start(next)
    }
    private fun owner(handle: Long) = source?.takeIf { it.session.handle == handle && !it.revoked }
    fun hasActiveChatHandle(): Boolean = source?.takeUnless { it.revoked }?.room?.running() == true
    @Synchronized fun refreshRoom(sessionHandle: Long): Boolean {
        val s = owner(sessionHandle) ?: return false
        if (!s.room.refresh()) startRoom(s)
        return true
    }
    @Synchronized fun reconnectRoom(sessionHandle: Long): Boolean {
        val s = owner(sessionHandle) ?: return false
        startRoom(s)
        return true
    }
    @Synchronized fun leaveRoom(sessionHandle: Long): Boolean {
        val s = owner(sessionHandle) ?: return false
        return s.room.presence(false)
    }
    @Synchronized fun refreshConversations(sessionHandle: Long): Boolean {
        val s = owner(sessionHandle) ?: return false
        if (!s.conversations.refresh()) startInbox(s)
        return true
    }
    @Synchronized fun refreshNotices(sessionHandle: Long): Boolean {
        val s = owner(sessionHandle) ?: return false
        if (!s.notices.refresh()) startNotices(s)
        return true
    }
    @Synchronized fun setRoomPresence(sessionHandle: Long, active: Boolean): Boolean {
        val s = owner(sessionHandle) ?: return false
        if ((visibleRoomOwner == sessionHandle) == active) return true
        if (active) visibleRoomOwner = sessionHandle else visibleRoomOwner = null
        return s.room.presence(active)
    }
    private fun startRoom(s: RealtimeSource) {
        s.room.start(scope, s.session.handle) { f ->
            val event = onRoom(s, f)
            if (event != null && active(s)) events.emit(SourceEvent(s, event))
        }
        s.room.presence(visibleRoomOwner == s.session.handle)
    }
    private fun startInbox(s: RealtimeSource) = s.conversations.start(scope, s.session.handle) { f -> onInbox(s, f) }
    private fun startNotices(s: RealtimeSource) = s.notices.start(scope, s.session.handle) { f -> onNotices(s, f) }

    private fun phase(type: String) = when (type) {
        "connecting" -> RealtimeStatus.Connecting
        "ready" -> RealtimeStatus.Connected
        "reconnecting" -> RealtimeStatus.Reconnecting
        "failed", "ended" -> RealtimeStatus.Failed
        else -> null
    }
    private fun label(status: RealtimeStatus) = when (status) {
        RealtimeStatus.Connecting -> "正在连接聊天室"
        RealtimeStatus.Connected -> "聊天室已连接"
        RealtimeStatus.Reconnecting -> "连接中断，正在重新连接"
        RealtimeStatus.Failed -> "聊天室连接失败"
        RealtimeStatus.Disconnected -> "聊天室未连接"
    }
    @Synchronized private fun onRoom(s: RealtimeSource, frame: JSONObject): ChatRoomEvent? {
        if (!active(s)) return null
        val old = rooms.value?.value ?: ChatRoomSnapshot()
        val type = frame.getString("type")
        val status = phase(type)
        var event: ChatRoomEvent? = null
        val state = when {
            status != null -> old.copy(status = status, label = label(status),
                nodeName = if (type == "ready") frame.optString("nodeName").trim() else old.nodeName,
                refreshing = status == RealtimeStatus.Connecting || status == RealtimeStatus.Connected,
                error = if (status == RealtimeStatus.Failed) frame.streamError() else null)
            type == "refreshing" -> old.copy(refreshing = true)
            type == "snapshot" -> s.room.head(old, frame.getJSONObject("data"), ++version).let {
                if (old.status == RealtimeStatus.Failed) it.copy(error = old.error) else it
            }
            type == "syncError" -> old.copy(refreshing = false, error = frame.streamError())
            type == "roster" -> s.room.roster(old, frame)
            else -> {
                val e = s.room.event(frame) ?: return null
                event = e
                if (e is ChatRoomEvent.Message && e.created && !e.message.unavailable) deliveries.tryEmit(SourceEvent(s, RealtimeSignal.Chat(e.message)))
                s.room.apply(old, e)
            }
        }
        rooms.value = SourceEvent(s, state)
        return event
    }
    @Synchronized private fun onInbox(s: RealtimeSource, frame: JSONObject) {
        if (!active(s)) return
        val old = inboxes.value?.value ?: ConversationStreamState()
        val type = frame.getString("type"); val status = phase(type)
        val state = when {
            status != null -> old.copy(status = status, refreshing = status == RealtimeStatus.Connecting || status == RealtimeStatus.Connected,
                error = if (status == RealtimeStatus.Failed) frame.streamError() else null)
            type == "refreshing" -> old.copy(refreshing = true)
            type == "syncError" -> old.copy(refreshing = false, error = frame.streamError())
            type == "snapshot" -> {
                val snapshot = s.conversations.snapshot(frame, ++version)
                if (frame.getString("reason") == "changed" && old.snapshot != null) {
                    val past = old.snapshot.rows.associateBy { it.peerId }
                    val lastSeen = old.snapshot.rows.maxOfOrNull { decimalKey(it.lastId) }
                    for (row in snapshot.rows) {
                        val peer = past[row.peerId]
                        val newer = if (peer != null) decimalKey(row.lastId) > decimalKey(peer.lastId)
                            else lastSeen == null || decimalKey(row.lastId) > lastSeen
                        if (row.available && row.messageAvailable && !row.fromMe && row.unread > 0 && newer)
                            deliveries.tryEmit(SourceEvent(s, RealtimeSignal.Private(row)))
                    }
                }
                old.copy(snapshot = snapshot, refreshing = false, error = old.error.takeIf { old.status == RealtimeStatus.Failed })
            }
            else -> error("未知私信订阅状态")
        }
        inboxes.value = SourceEvent(s, state)
    }
    @Synchronized private fun onNotices(s: RealtimeSource, frame: JSONObject) {
        if (!active(s)) return
        val old = notices.value?.value ?: NoticeStreamState()
        val type = frame.getString("type"); val status = phase(type)
        val state = when {
            status != null -> old.copy(status = status, refreshing = status == RealtimeStatus.Connecting || status == RealtimeStatus.Connected,
                error = if (status == RealtimeStatus.Failed) frame.streamError() else null)
            type == "refreshing" -> old.copy(refreshing = true)
            type == "syncError" -> old.copy(refreshing = false, error = frame.streamError())
            type == "snapshot" -> {
                val snapshot = s.notices.snapshot(frame, ++version)
                if (frame.getString("reason") == "changed" && old.snapshot != null) {
                    val prior = old.snapshot.rows
                    val lastTime = prior.maxOfOrNull { it.createdAt }
                    snapshot.rows.firstOrNull { n -> !n.read && (lastTime == null || n.createdAt >= lastTime) && prior.none { it.id == n.id } }
                        ?.let { deliveries.tryEmit(SourceEvent(s, RealtimeSignal.Notice(it))) }
                }
                old.copy(snapshot = snapshot, refreshing = false, error = old.error.takeIf { old.status == RealtimeStatus.Failed })
            }
            else -> error("未知通知订阅状态")
        }
        notices.value = SourceEvent(s, state)
    }
    private fun decimalKey(id: String) = id.padStart(20, '0')
}
