package dev.fishpi.mobile.feature.chat

import android.os.SystemClock
import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.realtime.ChatRoomSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface HistoryResult {
    data class Page(val added: List<ChatRoomMessage>, val exhausted: Boolean, val revision: Long) : HistoryResult
    data class Failure(val reason: String) : HistoryResult
    data object Cancelled : HistoryResult
}

private typealias RoomPatch = (ChatRoomMessage) -> ChatRoomMessage?

internal class RoomTimeline(
    private val handle: Long,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<ChatState>,
    private val rows: MutableStateFlow<List<ChatRoomMessage>>,
    private val render: () -> Unit,
    private val blocked: (ChatRoomMessage) -> Boolean,
    private val error: (String) -> Unit,
) {
    private val numeric = compareBy<ChatRoomMessage>({ it.oId.trimStart('0').length }, { it.oId.trimStart('0') })
    private var snapshot: ChatRoomSnapshot? = null
    private var context = false
    val inContext: Boolean get() = context
    private var before: String? = null
    private var after: String? = null
    private var request: Job? = null
    private var locateJob: Job? = null
    private var locateHoldUntil = 0L
    private val receipts = mutableMapOf<String, Job>()
    private val inFlight = mutableSetOf<Journal>()
    private class Journal {
        val patches = mutableMapOf<String, MutableList<RoomPatch>>()
        fun apply(row: ChatRoomMessage): ChatRoomMessage? {
            var current: ChatRoomMessage? = row
            for (patch in patches[row.oId].orEmpty()) current = current?.let(patch)
            return current
        }
    }
    private val removed = mutableSetOf<String>()
    private class Extra(val row: ChatRoomMessage, val after: String?)
    private val extras = mutableListOf<Extra>()
    private class Echo(val localId: String, val message: ChatRoomMessage, var boundId: String? = null)
    private val echoes = mutableListOf<Echo>()
    @Volatile
    private var echoKeyMap: Map<String, String> = emptyMap()
    @Volatile
    private var boundEchoIds: Set<String> = emptySet()
    private var echoSequence = 0L
    val echoKeys: Map<String, String> get() = echoKeyMap
    private var page = emptyMap<String, ChatRoomMessage>()
    private fun note(id: String, patch: RoomPatch) { for (j in inFlight) j.patches.getOrPut(id) { mutableListOf() }.add(patch) }
    private fun publish(trim: Boolean = false) {
        var list = page.values.sortedWith(numeric)
        if (trim && !context && state.value.shouldFollowBottom && request?.isActive != true && list.size > 520) {
            list = list.takeLast(440); page = list.associateBy { it.oId }; before = list.first().oId
            state.update { it.copy(hasMoreHistory = true) }
        }
        val merged: List<ChatRoomMessage> = if (extras.isEmpty()) list else {
            val known = list.mapTo(HashSet(list.size)) { it.oId }
            val after = HashMap<String, MutableList<ChatRoomMessage>>()
            val orphan = ArrayList<ChatRoomMessage>()
            for (extra in extras) {
                val at = extraMillis(extra.row)
                if (at != null) {
                    if (list.isEmpty()) { orphan += extra.row; continue }
                    val first = list.first().oId.toLongOrNull()
                    if (first != null && at < first) continue
                    val anchor = list.lastOrNull { message -> message.oId.toLongOrNull()?.let { it <= at } == true }?.oId
                    if (anchor == null) orphan += extra.row else after.getOrPut(anchor) { mutableListOf() } += extra.row
                    continue
                }
                val anchor = extra.after?.takeIf(known::contains)
                if (anchor == null) orphan += extra.row else after.getOrPut(anchor) { mutableListOf() } += extra.row
            }
            val out = ArrayList<ChatRoomMessage>(list.size + extras.size)
            for (row in list) { out += row; after[row.oId]?.let(out::addAll) }
            out += orphan
            out
        }
        val iterator = echoes.iterator()
        while (iterator.hasNext()) {
            val echo = iterator.next()
            val bound = echo.boundId ?: continue
            if (bound in page || bound in removed) {
                iterator.remove()
                echoKeyMap = echoKeyMap - echo.localId
            }
        }
        val visible = if (context || echoes.isEmpty()) merged else merged + echoes.map { it.message }
        val live = echoes.mapTo(HashSet(echoes.size)) { it.localId }
        boundEchoIds = echoes.mapNotNullTo(HashSet()) { it.boundId }
        echoKeyMap = echoKeyMap.filterKeys { it in page || it in live || it in boundEchoIds }
        rows.value = visible
        render()
    }
    fun echo(message: ChatRoomMessage): String {
        val localId = "echo:${++echoSequence}"
        echoes += Echo(localId, message.copy(oId = localId))
        echoKeyMap = echoKeyMap + (localId to localId)
        publish()
        return localId
    }
    fun bindEcho(localId: String, realId: String) {
        val echo = echoes.firstOrNull { it.localId == localId } ?: return
        if (echo.boundId == realId) return
        echo.boundId?.let { previous -> echoKeyMap = echoKeyMap - previous }
        echo.boundId = realId
        echoKeyMap = echoKeyMap + (realId to localId)
        publish()
    }
    fun dropEcho(localId: String) {
        val echo = echoes.firstOrNull { it.localId == localId } ?: return
        echoes.remove(echo)
        val bound = echo.boundId
        if (bound == null || bound !in page) {
            echoKeyMap = echoKeyMap.filterKeys { key -> key != localId && key != bound }
        }
        publish()
    }
    fun hasBoundEcho(id: String): Boolean = id in boundEchoIds
    private fun extraMillis(row: ChatRoomMessage): Long? {
        val raw = row.time.toLongOrNull() ?: return null
        return if (raw in 1L..999_999_999_999L) raw * 1_000L else raw
    }
    fun snapshot(next: ChatRoomSnapshot) {
        val previous = snapshot; snapshot = next
        if (!next.initialized) return
        if (previous == null || next.version != previous.version) {
            if (context || state.value.location?.ready == true || (page.isNotEmpty() && SystemClock.elapsedRealtime() < locateHoldUntil)) return
            receipts.values.forEach { it.cancel() }; receipts.clear(); removed.clear()
            applyHead(next)
            return
        }
        if (!context && next.messages != previous.messages) {
            val first = next.messages.firstOrNull()
            val missing = previous.messages.filter { old -> next.messages.none { it.oId == old.oId } && (first == null || numeric.compare(old, first) >= 0) }
            page = (page - missing.map { it.oId }.toSet()) + next.messages.filterNot { it.oId in removed }.associateBy { it.oId }
            publish(trim = true)
        }
    }
    fun latest(): Boolean {
        state.value.location?.let { releaseLocate(it.request) }
        val head = snapshot?.takeIf { it.initialized } ?: return false
        locateHoldUntil = 0L
        applyHead(head)
        return true
    }
    private fun applyHead(head: ChatRoomSnapshot) {
        request?.cancel(); request = null; context = false; after = null; before = head.nextBefore
        historyRevision++
        page = head.messages.filterNot { it.oId in removed }.associateBy { it.oId }; publish()
        state.update { it.copy(hasMoreHistory = head.hasMore, hasLaterHistory = false, contextWindow = false, isLoadingMore = false, loadingLater = false, windowRevision = historyRevision) }
    }
    fun event(m: ChatRoomMessage, created: Boolean) {
        note(m.oId) { m }
        if (m.oId in removed) return
        if (m.oId in page) {
            page = page + (m.oId to m)
            publish(trim = created)
            return
        }
        if (!created || context) return
        page = page + (m.oId to m)
        publish(trim = true)
    }
    fun reconcile(id: String, onFailure: () -> Unit) {
        receipts.remove(id)?.cancel()
        val j = Journal()
        receipts[id] = scope.launch {
            inFlight.add(j)
            try {
                val m = RoomMessagesNative::message.read(handle,roomBody("id" to id)).toChatRoomMessage()
                require(m.oId == id) { "消息编号不匹配" }
                val latest = j.apply(m) ?: return@launch
                if (id !in removed && (id in page || !context)) { page = page + (id to latest); publish(trim = true) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { onFailure(); error("回执已收到，当前消息复核失败：${e.roomReason()}") }
            finally { inFlight.remove(j); if (receipts[id] === coroutineContext[Job]) receipts.remove(id) }
        }
    }
    fun system(m: ChatRoomMessage) {
        if (context || m.oId in page || extras.any { it.row.oId == m.oId }) return
        extras += Extra(m, page.values.maxWithOrNull(numeric)?.oId)
        if (extras.size > 60) extras.removeAt(0)
        publish()
    }
    fun update(id: String, change: (ChatRoomMessage) -> ChatRoomMessage) {
        note(id, change); page[id]?.let { page = page + (id to change(it)); publish() }
    }
    fun remove(id: String) {
        removed += id; note(id) { null }; page = page - id; publish()
        if (state.value.location?.messageId == id) {
            locateJob?.cancel()
            fail("目标消息已撤回")
        }
    }
    fun locate(id: String, serial: Int) {
        locateJob?.cancel(); locateJob = null
        request?.cancel(); request = null
        val target = RoomLocation(id, serial)
        state.update { it.copy(isLoadingMore = false, loadingLater = false, location = target) }
        if (!id.matches(Regex("[0-9]{1,32}"))) return fail("消息 ID 无效")
        if (id in removed) return fail("目标消息已撤回")
        fun found() {
            if (!available(page[id])) return
            state.update { it.copy(location = target.copy(ready = true), isLoading = false, shouldFollowBottom = false) }
        }
        if (id in page) return found()
        locateJob = scope.launch {
            val j = Journal(); inFlight.add(j)
            try {
                val p = RoomMessagesNative::context.read(handle, roomBody("id" to id)); require(p.getString("anchorId") == id) { "定位编号不匹配" }
                val window = p.roomRows().filterNot { it.oId in removed }.mapNotNull(j::apply).associateBy { it.oId }
                if (state.value.location != target || !available(window[id])) return@launch
                val older = p.getString("nextBefore")
                val newer = p.getString("nextAfter")
                val hasOlder = p.getBoolean("hasMoreBefore")
                val hasNewer = p.getBoolean("hasMoreAfter")
                context = true; extras.clear(); page = window; historyRevision++
                before = older; after = newer; publish()
                state.update { it.copy(hasMoreHistory = hasOlder, hasLaterHistory = hasNewer, contextWindow = true, windowRevision = historyRevision) }; found()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (state.value.location == target) {
                    val status = (e as? AccountFailure)?.status
                    val retryable = status == null || status == 408 || status == 429 || status >= 500
                    fail(e.roomReason(), retryable)
                }
            } finally {
                inFlight.remove(j); if (locateJob === coroutineContext[Job]) locateJob = null
            }
        }
    }
    fun releaseLocate(serial: Int) {
        if (state.value.location?.request != serial) return
        locateJob?.cancel(); locateJob = null
        state.update { it.copy(location = null) }
    }
    fun confirmLocation(serial: Int): Boolean {
        val target = state.value.location ?: return false
        if (target.request != serial || !target.ready || !available(page[target.messageId])) return false
        locateHoldUntil = SystemClock.elapsedRealtime() + LOCATE_HOLD_MS
        val follow = !context && page.values.maxWithOrNull(numeric)?.oId == target.messageId
        state.update { it.copy(shouldFollowBottom = follow) }
        releaseLocate(serial)
        return true
    }
    fun locationTimedOut(serial: Int) {
        val target = state.value.location ?: return
        if (target.request == serial && target.ready && available(page[target.messageId])) {
            fail("未能显示目标消息，请重试", retryable = true)
        }
    }
    private fun available(message: ChatRoomMessage?): Boolean {
        when {
            message == null || message.unavailable -> fail("目标消息已不可见或已撤回")
            blocked(message) -> fail("目标消息已被过滤")
            else -> return true
        }
        return false
    }
    private fun fail(reason: String, retryable: Boolean = false) {
        state.update { it.copy(location = it.location?.copy(ready = false, failure = reason, retryable = retryable)) }
    }
    var historyRevision = 0L
        private set

    fun more(later: Boolean, done: (HistoryResult) -> Unit) {
        if (request?.isActive == true || locateJob?.isActive == true) return done(HistoryResult.Failure("正在加载历史消息"))
        val available = if (later) state.value.hasLaterHistory else state.value.hasMoreHistory
        if (!available) {
            return done(HistoryResult.Page(emptyList(), true, historyRevision))
        }
        val cursor = (if (later) after else before) ?: return done(HistoryResult.Failure("缺少历史游标，请刷新重试"))
        state.update { it.copy(isLoadingMore = true, loadingLater = later) }
        request = scope.launch {
            val journal = Journal()
            inFlight.add(journal)
            var result: HistoryResult = HistoryResult.Cancelled
            try {
                val p = RoomMessagesNative::history.read(handle, roomBody((if (later) "after" else "before") to cursor))
                val more = p.getBoolean("hasMore")
                val next = p.opt(if (later) "nextAfter" else "nextBefore") as? String
                if (more) {
                    require(!next.isNullOrBlank()) { "历史游标缺失，请重试" }
                    val order = compareValuesBy(next, cursor, { it.trimStart('0').length }, { it.trimStart('0') })
                    require(if (later) order > 0 else order < 0) { "历史游标未推进，请重试" }
                }
                val added = p.roomRows().filterNot { it.oId in page || it.oId in removed }.mapNotNull(journal::apply).distinctBy { it.oId }
                if (later) after = next else before = next
                state.update { if (later) it.copy(hasLaterHistory = more) else it.copy(hasMoreHistory = more) }
                if (added.isNotEmpty()) {
                    historyRevision++
                    page = page + added.associateBy { it.oId }
                    publish()
                }
                result = HistoryResult.Page(added, !more, historyRevision)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                result = HistoryResult.Failure(e.roomReason())
            } finally {
                inFlight.remove(journal)
                if (coroutineContext[Job]?.isActive == true) state.update { it.copy(isLoadingMore = false, loadingLater = false) }
                done(result)
            }
        }
    }
}

private const val LOCATE_HOLD_MS = 5_000L
