package dev.fishpi.mobile.domain.privatechat

import android.content.Context
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.compat.content.safeWebSource
import dev.fishpi.mobile.data.AttachmentUploadQueue
import dev.fishpi.mobile.data.StreamConversation
import dev.fishpi.mobile.realtime.RealtimeConnectionManager
import dev.fishpi.mobile.utils.toChatTimeLabelOrNull
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Locale

internal fun String.peerKey() = trim().lowercase(Locale.ROOT)
private const val TRANSFER_PREVIEW = "跨端传输文本/文件"
private const val TRANSFER_AVATAR = "https://file.fishpi.cn/2022/06/e1541bfe4138c144285f11ea858b6bf6-ba777366.jpeg"

internal data class InboxRow(val participant: Participant, val preview: String, val timeLabel: String?, val unread: Long) {
    val key get() = participant.id
    val peer get() = "id:$key"
    val title get() = participant.title
    val avatar get() = safeWebSource(participant.avatar).orEmpty()
}

private val transferRow = InboxRow(Participant(TRANSFER_ID, "FileTransfer", "", TRANSFER_AVATAR), TRANSFER_PREVIEW, null, 0)
private fun Conversation.row() = InboxRow(peer, if (last.available) last.preview.ifBlank { "[消息]" } else "[正文不可用]",
    last.time.toChatTimeLabelOrNull(), unread.coerceAtLeast(0))
private fun StreamConversation.row() = InboxRow(Participant(peerId, userName, nickname, avatar, available, builtin),
    if (messageAvailable) preview.ifBlank { "[消息]" } else "[正文不可用]", sentAt.toChatTimeLabelOrNull(), unread.coerceAtLeast(0))
private fun compose(rows: List<InboxRow>) = listOf(rows.firstOrNull { it.key == TRANSFER_ID } ?: transferRow) + rows.filterNot { it.key == TRANSFER_ID }

internal data class InboxState(val rows: List<InboxRow> = listOf(transferRow), val loading: Boolean = false, val error: String? = null,
    val unread: Long = 0, val total: Long = 0, val page: Long = 0, val pages: Long = 0, val paging: Boolean = false,
    val pageError: String? = null)

internal class PrivateInbox(context: Context, private val session: AppSession) {
    private val api = ConversationApi(session.handle)
    private val queue = AttachmentUploadQueue.shared(context.applicationContext)
    private val peers = mutableMapOf<String, PrivatePeer>()
    private var scope: CoroutineScope? = null
    private val data = MutableStateFlow(InboxState())
    val state = data.asStateFlow()
    private var version = -1L
    private var request: Job? = null
    private var pageJob: Job? = null
    private var generation = 0L
    private var shown: PrivatePeer? = null
    private var lease = 0L
    private var closed = false

    fun peer(target: String): PrivatePeer {
        val raw = target.trim()
        val cached = peers[raw.peerKey()]
        if (cached != null) return cached
        val id = raw.takeIf { it.startsWith("id:") }?.removePrefix("id:")?.let { runCatching { checkedId(it) }.getOrNull() }
        val row = state.value.rows.firstOrNull { it.key == id }
        val participant = row?.participant ?: id?.let { Participant(it) } ?: Participant("", userName = raw)
        val peer = PrivatePeer(raw, participant, session, queue, api, onPreview = { _, _ -> },
            onRead = { RealtimeConnectionManager.refreshConversations(session.handle) }, initialUnread = row?.unread ?: 0)
        peers[raw.peerKey()] = peer
        return peer
    }

    fun show(peer: PrivatePeer): Long {
        shown?.pause()
        shown = peer
        lease++
        peer.resume()
        return lease
    }

    fun hide(ticket: Long) {
        if (ticket != lease) return
        shown?.pause(); shown = null
    }

    fun start() {
        if (scope != null || closed) return
        val owner = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate); scope = owner
        owner.launch {
            RealtimeConnectionManager.conversationsState(session.handle).collect { stream ->
                val snapshot = stream.snapshot
                if (snapshot != null && version != snapshot.version) {
                    version = snapshot.version; generation++; pageJob?.cancel(); request?.cancel(); request = null
                    data.update { it.copy(rows = compose(snapshot.rows.map { row -> row.row() }), unread = snapshot.unread,
                        total = snapshot.total, page = 1L, pages = snapshot.pageCount, paging = false) }
                }
                data.update { it.copy(loading = stream.refreshing || request?.isActive == true,
                    error = stream.error ?: if (snapshot == null) it.error else null) }
            }
        }
        refresh()
    }

    fun stop() {
        scope?.cancel(); scope = null; request = null; pageJob = null; generation++; version = -1L
        data.update { it.copy(loading = false, paging = false) }
    }

    fun refresh() {
        val owner = scope ?: return
        if (RealtimeConnectionManager.refreshConversations(session.handle)) return
        if (request?.isActive == true) return
        val ticket = ++generation; pageJob?.cancel()
        data.update { it.copy(loading = true, error = null, paging = false) }
        request = owner.launch {
            try {
                val page = api.list(1); val unread = api.unread()
                if (generation == ticket) data.update { it.copy(rows = compose(page.rows.map { row -> row.row() }), unread = unread,
                    page = 1L, pages = page.pages, total = page.total, loading = false, error = null, pageError = null) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (generation == ticket) data.update { it.copy(loading = false, error = e.label()) }
            } finally { if (generation == ticket) request = null }
        }
    }

    fun older() {
        val owner = scope ?: return
        val now = state.value
        if (now.loading || now.paging || now.page <= 0L || now.page >= now.pages) return
        val ticket = generation
        data.update { it.copy(paging = true, pageError = null) }
        pageJob = owner.launch {
            try {
                val page = api.list(now.page + 1)
                if (ticket == generation) data.update { it.copy(
                    rows = compose((it.rows + page.rows.map { row -> row.row() }).distinctBy(InboxRow::key)),
                    page = page.page, pages = page.pages, total = page.total, paging = false) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (ticket == generation) data.update { it.copy(paging = false, pageError = e.label()) }
            } finally { if (ticket == generation) pageJob = null }
        }
    }

    fun close() {
        stop(); closed = true
        peers.values.forEach { it.close() }; peers.clear(); shown = null
    }
}
