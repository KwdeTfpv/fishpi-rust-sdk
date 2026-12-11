package dev.fishpi.mobile.domain.privatechat

import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.compat.content.safeWebSource
import dev.fishpi.mobile.data.AttachmentUploadQueue
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.realtime.RealtimeConnectionManager
import dev.fishpi.mobile.realtime.RealtimeStatus
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class PeerState(
    val peer: Participant, val lines: List<PrivateLine> = emptyList(), val status: String = "等待连接",
    val loading: Boolean = false, val paging: Boolean = false, val more: Boolean = false,
    val historyError: String? = null, val pageError: String? = null, val readError: String? = null,
    val sendError: String? = null, val unknown: Boolean = false, val sending: Boolean = false,
    val actionError: String? = null, val scroll: Int = 0,
)

internal class PrivatePeer(val name: String, initial: Participant, private val session: AppSession, queue: AttachmentUploadQueue,
    private val api: ConversationApi, private val onPreview: (String, String) -> Unit, private val onRead: () -> Unit, initialUnread: Long = 0) {
    val handle = session.handle
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val user = session.user.userName
    val draft = PrivateDraft(handle, queue, scope)
    private val ledger = PrivateLedger(user)
    private val data = MutableStateFlow(PeerState(initial))
    val state = data.asStateFlow()
    private var active: CoroutineScope? = null
    private var version = 0L
    private var lastVersion = -1L
    private var before: String? = null
    private var more = false
    private var unread = initialUnread.coerceAtLeast(0)
    private var streamed = false
    private var visibleKey: String? = null
    private var nearBottom = true
    private var headReady = false
    private var markedKey: String? = null
    private var dirty = false
    private var withdrawing = false
    private var loading: Job? = null
    private var paging: Job? = null
    private var reading: Job? = null
    private val uncertain = mutableMapOf<String, Long>()
    private var closed = false

    fun resume() {
        if (active != null || closed) return
        val owner = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob()); active = owner
        val ticket = ++version
        headReady = false; visibleKey = null; markedKey = null; lastVersion = -1L
        owner.launch {
            RealtimeConnectionManager.conversationsState(handle).collect { stream ->
                if (version != ticket) return@collect
                val known = stream.snapshot?.rows?.firstOrNull { it.peerId == data.value.peer.id }
                if (known != null) { unread = known.unread; streamed = true }
                data.update { it.copy(status = stream.status.peerStatus(stream.error)) }
                val arrived = stream.snapshot?.version ?: return@collect
                if (lastVersion != arrived) { lastVersion = arrived; refresh() }
            }
        }
        refresh()
    }

    fun pause() {
        ++version
        active?.cancel(); active = null
        loading?.cancel(); paging?.cancel(); reading?.cancel()
        loading = null; paging = null; reading = null
        headReady = false; visibleKey = null; lastVersion = -1L; dirty = false
        data.update { it.copy(status = "已暂停", loading = false, paging = false) }
    }

    fun reconnect() {
        if (active == null) return
        RealtimeConnectionManager.refreshConversations(handle)
        pause(); resume()
    }

    fun refresh() {
        val owner = active ?: return
        if (loading?.isActive == true) { dirty = true; return }
        dirty = false
        val ticket = version
        paging?.cancel()
        data.update { it.copy(loading = true, paging = false, historyError = null, pageError = null) }
        val fence = ledger.knownKeys
        loading = owner.launch {
            try {
                val peer = ensurePeer()
                val head = try { head(peer, fence) } catch (e: Exception) {
                    if (e is CancellationException || !e.missing()) throw e
                    Head(emptyList(), peer, null, true)
                }
                if (version != ticket) return@launch
                val wasEmpty = ledger.serverCount == 0
                ledger.head(head.rows, fence, head.exhausted)
                before = head.before; more = head.before != null
                headReady = true
                data.update { it.copy(peer = head.peer, loading = false, more = more) }
                publish(follow = nearBottom && wasEmpty)
                if (!streamed && !head.peer.builtin) try { unread = api.overview(head.peer.id).unread } catch (e: CancellationException) { throw e } catch (failure: Exception) { }
                maybeRead()
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (version == ticket) data.update { it.copy(loading = false, historyError = e.label()) }
            } finally {
                if (ticket == version) { loading = null; if (dirty && active != null) refresh() }
            }
        }
    }

    fun older(beforeInsert: () -> Unit) {
        val owner = active ?: return
        if (!headReady || data.value.loading || data.value.paging || !more) return
        val cursor = before ?: return
        val ticket = version
        data.update { it.copy(paging = true, pageError = null) }
        paging = owner.launch {
            try {
                val page = api.history(data.value.peer.id, cursor)
                if (ticket != version) return@launch
                beforeInsert()
                ledger.prepend(page.rows.map { it.message(page.peer) })
                before = page.before; more = page.before != null
                data.update { it.copy(lines = ledger.lines(), paging = false, more = more) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (ticket == version) data.update { it.copy(paging = false, pageError = e.label()) }
            } finally { if (ticket == version) paging = null }
        }
    }

    fun viewport(lastServerId: String?, atBottom: Boolean) {
        visibleKey = lastServerId; nearBottom = atBottom; maybeRead()
    }

    fun retryRead() { data.update { it.copy(readError = null) }; markedKey = null; maybeRead() }

    private fun maybeRead() {
        if (data.value.peer.builtin) return
        val owner = active ?: return
        if (!headReady || unread == 0L || visibleKey == null || visibleKey != ledger.lastServerKey ||
            markedKey == visibleKey || reading?.isActive == true || data.value.readError != null) return
        val ticket = version; val key = visibleKey ?: return
        reading = owner.launch {
            try {
                api.markRead(data.value.peer.id, actionKey())
                val remaining = api.overview(data.value.peer.id).unread
                if (ticket == version) {
                    check(remaining == 0L) { "服务器尚未确认此会话已读" }
                    markedKey = key; unread = 0; onRead()
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (ticket == version) data.update { it.copy(readError = e.label()) }
            } finally {
                if (ticket == version) { reading = null; if (visibleKey != key) maybeRead() }
            }
        }
    }

    fun submit(text: String) {
        if (closed || data.value.sending) return
        draft.edit(text)
        val snapshot = draft.state.value
        if (snapshot.revision in uncertain.values) { refresh(); return }
        val owner = active ?: return
        val ticket = version
        data.update { it.copy(sending = true, sendError = null) }
        owner.launch {
            var local: String? = null
            try {
                val content = draft.resolve(snapshot)
                check(content.isNotBlank()) { "没有可发送的内容" }
                check(content.length <= 10240) { "私信不能超过 10240 个 UTF-16 单元" }
                check(version == ticket && !closed) { "会话已暂停，草稿已保留" }
                check(headReady) { "请先加载私信历史，再发送" }
                local = ledger.submit(content, session.user.userAvatarUrl); publish(true)
                val sent = api.send(data.value.peer.id, actionKey(), content)
                if (closed) return@launch
                ledger.reject(local)
                draft.commit(snapshot.revision); onPreview(content, "")
                try { api.detail(data.value.peer.id, sent.id) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    errorMessage("已收到发送回执，详情核对：${e.label()}")
                }
                refresh()
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (!closed) {
                    val key = local
                    if (key == null) data.update { it.copy(sendError = e.label()) }
                    else if (ledger.lines().any { it.key == key && it.pending }) {
                        if (e is IllegalStateException) {
                            ledger.reject(key)
                            data.update { it.copy(sendError = "${e.message ?: "发送失败"}，草稿已保留。") }
                        } else {
                            uncertain[key] = snapshot.revision
                        }
                    } else draft.commit(snapshot.revision)
                }
            } finally { if (!closed) { data.update { it.copy(sending = false) }; publish() } }
        }
    }

    fun revoke(id: String) {
        val line = data.value.lines.find { it.message.oId == id } ?: return
        val owner = active ?: return
        if (withdrawing || line.pending || line.revoked || !line.message.userName.equals(user, true)) return
        withdrawing = true
        owner.launch {
            try {
                api.withdraw(data.value.peer.id, id, actionKey())
                ledger.revoke(id); publish(); data.update { it.copy(actionError = null) }
                refresh()
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                errorMessage("撤回未获确认：${e.label()}")
            } finally { if (active === owner) withdrawing = false }
        }
    }

    fun errorMessage(message: String?) = data.update { it.copy(actionError = message) }

    private fun publish(follow: Boolean = false) {
        val lines = ledger.lines()
        val pending = lines.filter { it.pending }.mapTo(HashSet()) { it.key }
        uncertain.keys.toList().filterNot { it in pending }.forEach { id -> uncertain.remove(id)?.let(draft::commit) }
        data.update { it.copy(lines = lines, unknown = uncertain.isNotEmpty(), scroll = it.scroll + if (follow) 1 else 0) }
    }

    fun close() { closed = true; pause(); scope.cancel(); draft.close() }

    private suspend fun ensurePeer(): Participant {
        val known = data.value.peer
        val id = known.id.ifBlank { api.resolve(name).id }
        check(id != session.user.userId) { "不能向自己发送私信" }
        return if (id == known.id) known else known.copy(id = id)
    }

    private data class Head(val rows: List<ChatRoomMessage>, val peer: Participant, val before: String?, val exhausted: Boolean)

    private suspend fun head(peer: Participant, fence: Set<String>): Head {
        var page = api.history(peer.id, null)
        var rows = page.rows
        var cursor = page.before
        var guard = 0
        while (cursor != null && fence.isNotEmpty() && rows.none { it.id in fence }) {
            check(++guard < 200) { "私信历史分页过多，请稍后重试" }
            page = api.history(peer.id, cursor)
            rows = page.rows + rows
            cursor = page.before
        }
        return Head(rows.map { it.message(page.peer) }, page.peer, cursor, cursor == null)
    }

    private fun DirectMessage.message(peer: Participant): ChatRoomMessage {
        val content = if (available) body.privateDisplay() else "[正文不可用]"
        return ChatRoomMessage(oId = id,
            userName = if (mine) session.user.userName else peer.userName,
            userNickname = if (mine) session.user.userNickname else peer.nickname,
            userAvatarURL = safeWebSource(if (mine) session.user.userAvatarUrl else peer.avatar).orEmpty(),
            content = content, media = content.privateMedia(), time = time,
            authorId = if (mine) session.user.userId else peer.id)
    }
}

private fun RealtimeStatus.peerStatus(error: String?): String = when {
    error != null -> "连接失败：$error"
    this == RealtimeStatus.Connected -> "已连接"
    this == RealtimeStatus.Connecting -> "正在连接"
    this == RealtimeStatus.Reconnecting -> "正在重连"
    this == RealtimeStatus.Failed -> "连接失败"
    else -> "已断开"
}
