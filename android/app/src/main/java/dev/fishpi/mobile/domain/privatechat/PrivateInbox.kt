package dev.fishpi.mobile.domain.privatechat

import android.content.Context
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.shared.content.safeWebSource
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
    val pageError: String? = null) {
    val canPage get() = page in 1L until pages && !paging && !loading && pageError == null
}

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
        peers.values.firstOrNull { cachedPeer ->
            val known = cachedPeer.state.value.peer
            if (id != null) known.id == id else known.userName.isNotBlank() && known.userName.peerKey() == raw.peerKey()
        }?.let { return it }
        val row = state.value.rows.firstOrNull { it.key == id }
        val participant = row?.participant ?: id?.let { Participant(it) } ?: Participant("", userName = raw)
        val peer = PrivatePeer(raw, participant, session, queue, api, onPreview = { _, _ -> refresh() },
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
                    version = snapshot.version
                    generation++; request?.cancel(); request = null
                    replaceHead(owner, snapshot.rows.map { it.row() }, snapshot.pageCount, snapshot.total, snapshot.unread)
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
                if (generation == ticket) replaceHead(owner, page.rows.map { it.row() }, page.pages, page.total, unread)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (generation == ticket) data.update { it.copy(loading = false, error = e.label()) }
            } finally { if (generation == ticket) request = null }
        }
    }

    private var covered = emptyList<InboxRow>()
    private var targetPage = 1L

    private fun replaceHead(owner: CoroutineScope, head: List<InboxRow>, pages: Long, total: Long, unread: Long) {
        pageJob?.cancel()
        val prior = data.value
        targetPage = maxOf(targetPage, prior.page).coerceAtMost(pages.coerceAtLeast(1L))
        covered = head
        val keep = targetPage > 1
        data.value = prior.copy(rows = window(keep), unread = unread, total = total, page = 1L, pages = pages,
            paging = false, loading = false, error = null, pageError = prior.pageError.takeIf { pages > 1 })
        if (keep && prior.pageError == null) readThrough(owner)
    }

    private fun window(keep: Boolean) = compose((covered + if (keep) data.value.rows else emptyList()).distinctBy(InboxRow::key))

    fun older() {
        val owner = scope ?: return
        val now = state.value
        if (now.loading || now.paging || now.page <= 0L || now.page >= now.pages) return
        targetPage = maxOf(targetPage, now.page + 1)
        readThrough(owner)
    }

    private fun readThrough(owner: CoroutineScope) {
        val ticket = generation
        data.update { it.copy(paging = true, pageError = null) }
        pageJob = owner.launch {
            try {
                while (data.value.page < targetPage) {
                    val page = api.list(data.value.page + 1)
                    if (ticket != generation) return@launch
                    covered = (covered + page.rows.map { it.row() }).distinctBy(InboxRow::key)
                    targetPage = targetPage.coerceAtMost(page.pages.coerceAtLeast(1L))
                    data.update { it.copy(rows = window(page.page < targetPage), page = page.page,
                        pages = page.pages, total = page.total) }
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (ticket == generation) data.update { it.copy(pageError = "第 ${it.page + 1} 页：${e.label()}") }
            } finally {
                if (ticket == generation) { pageJob = null; data.update { it.copy(paging = false) } }
            }
        }
    }

    fun close() {
        stop(); closed = true
        peers.values.forEach { it.close() }; peers.clear(); shown = null
    }
}
