package dev.fishpi.mobile.realtime

import dev.fishpi.mobile.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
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
    private var version = 0L
    private var visibleRoomOwner: Long? = null
    private val rooms = MutableStateFlow<SourceEvent<ChatRoomSnapshot>?>(null)
    private val inboxes = MutableStateFlow<SourceEvent<ConversationStreamState>?>(null)
    private val notices = MutableStateFlow<SourceEvent<NoticeStreamState>?>(null)
    private val events = MutableSharedFlow<SourceEvent<ChatRoomEvent>>(extraBufferCapacity = 64)
    private val deliveries = Channel<SourceEvent<RealtimeSignal>>(Channel.BUFFERED)
    internal val signals = deliveries.receiveAsFlow()
    private var watermarkOwner: RealtimeSession? = null
    private var lastMessage: String? = null
    private var lastNotice: Long? = null
    private val noticeIds = mutableSetOf<String>()
    private val peerIds = mutableMapOf<String, String>()
    private val inboxRecovery = Recovery()
    private val noticeRecovery = Recovery()

    private class Recovery {
        private var job: Job? = null
        private var backoff = 2L
        fun clear() { job?.cancel(); job = null; backoff = 2L }
        fun observe(source: RealtimeSource, frame: JSONObject, retry: (Long) -> Boolean) {
            when (frame.getString("type")) {
                "snapshot" -> if (frame.optString("reason") != "offline") clear()
                "failed", "syncError", "ended" -> {
                    val error = frame.getJSONObject("error")
                    if (error.optInt("status") in setOf(400, 401, 403, 404, 422) || error.optString("kind") == "expired" || error.optString("code") == "insufficient_scope") {
                        clear(); return
                    }
                    job?.cancel()
                    val seconds = maxOf(backoff, error.optLong("retryAfter", 0L)).coerceAtMost(Long.MAX_VALUE / 1000)
                    backoff = (backoff * 2).coerceAtMost(120L)
                    job = scope.launch {
                        delay(seconds * 1000)
                        if (active(source)) retry(source.session.handle)
                    }
                }
            }
        }
    }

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
        startStreams(next)
    }
    private fun startStreams(next: RealtimeSession) {
        if (watermarkOwner != next) {
            watermarkOwner = next
            lastMessage = null; lastNotice = null
            peerIds.clear(); noticeIds.clear()
        }
        val s = RealtimeSource(next)
        source = s
        startRoom(s); startInbox(s); startNotices(s)
    }
    @Synchronized fun stop() {
        val old = source
        source = null
        visibleRoomOwner = null
        old?.let { it.revoked = true; it.room.stop(); it.conversations.stop(); it.notices.stop() }
        inboxRecovery.clear(); noticeRecovery.clear()
        rooms.value = null; inboxes.value = null; notices.value = null
    }
    @Synchronized fun restart() {
        val next = source?.takeUnless { it.revoked }?.session ?: return
        val visible = visibleRoomOwner == next.handle
        stop()
        if (visible) visibleRoomOwner = next.handle
        startStreams(next)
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
    @Synchronized fun prepareRoomReconnect(sessionHandle: Long): Boolean {
        val s = owner(sessionHandle) ?: return false
        s.room.presence(false)
        return true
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
                if (e is ChatRoomEvent.Message && e.created && !e.message.unavailable) deliver(s, RealtimeSignal.Chat(e.message))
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
                val floor = lastMessage
                for (row in snapshot.rows) {
                    val id = decimalKey(row.lastId)
                    val prior = peerIds[row.peerId] ?: floor
                    if (prior != null && id > prior && row.available && row.messageAvailable && !row.fromMe && row.unread > 0) {
                        deliver(s, RealtimeSignal.Private(row))
                    }
                    peerIds[row.peerId] = maxOf(prior.orEmpty(), id)
                }
                lastMessage = maxOf(floor.orEmpty(), snapshot.rows.maxOfOrNull { decimalKey(it.lastId) }.orEmpty())
                old.copy(snapshot = snapshot, refreshing = false, error = old.error.takeIf { old.status == RealtimeStatus.Failed })
            }
            else -> error("未知私信订阅状态")
        }
        inboxRecovery.observe(s, frame, ::refreshConversations)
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
                val floor = lastNotice
                val newest = maxOf(floor ?: 0L, snapshot.rows.maxOfOrNull { it.createdAt } ?: 0L)
                if (floor != null) {
                    snapshot.rows.firstOrNull { !it.read && it.createdAt >= floor && it.id !in noticeIds }
                        ?.let { deliver(s, RealtimeSignal.Notice(it)) }
                }
                if (newest != floor) noticeIds.clear()
                snapshot.rows.filter { it.createdAt == newest }.mapTo(noticeIds) { it.id }
                lastNotice = newest
                old.copy(snapshot = snapshot, refreshing = false, error = old.error.takeIf { old.status == RealtimeStatus.Failed })
            }
            else -> error("未知通知订阅状态")
        }
        noticeRecovery.observe(s, frame, ::refreshNotices)
        notices.value = SourceEvent(s, state)
    }
    private fun deliver(s: RealtimeSource, signal: RealtimeSignal) {
        val event = SourceEvent(s, signal)
        if (deliveries.trySend(event).isFailure) scope.launch { deliveries.send(event) }
    }
    private fun decimalKey(id: String) = id.padStart(20, '0')
}
