package dev.fishpi.mobile.domain.feed

import dev.fishpi.mobile.data.HomeFeedAccount
import dev.fishpi.mobile.data.MoonRow
import dev.fishpi.mobile.data.SessionStream
import dev.fishpi.mobile.data.homeFeedError
import dev.fishpi.mobile.data.streamError
import dev.fishpi.mobile.utils.toChatTimeLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import android.os.SystemClock

internal class FeedReader(private val scope: CoroutineScope, private val api: HomeFeedAccount, private val handle: Long) {
    private val stream = object : SessionStream(4) {}
    private val state = MutableStateFlow(FeedTimeline())
    val timeline = state.asStateFlow()
    private var active = false
    private var read: Job? = null
    private var reconcileAgain = false
    private var deferredRefresh = false
    private var lastLoadedAt = 0L

    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        if (active) {
            if (deferredRefresh) refresh()
            else if (SystemClock.elapsedRealtime() - lastLoadedAt >= 30_000L) reconcile()
            startStream()
        } else {
            stream.stop()
            read?.cancel(); read = null
            reconcileAgain = false
            state.update { it.copy(refreshing = false, loadingOlder = false) }
        }
    }

    private fun startStream() {
        stream.start(scope, handle) { frame ->
            when (frame.getString("type")) {
                "ready" -> state.update { it.copy(streamError = null) }
                "failed", "ended" -> state.update { it.copy(streamError = frame.streamError()) }
                "reconnecting" -> state.update { it.copy(streamError = "实时订阅正在重新连接，仍可手动刷新。") }
                "breezemoonsChanged" -> {
                    val ready = frame.optString("reason") == "ready"
                    val busy = read?.isActive == true
                    val settled = SystemClock.elapsedRealtime() - lastLoadedAt < 2_000L
                    if (!(ready && (busy || settled))) {
                        if (busy) reconcileAgain = true else reconcile()
                    }
                }
            }
        }
    }

    fun reconnect() { if (active) startStream() }

    fun refresh() {
        if (!active) { deferredRefresh = true; return }
        deferredRefresh = false
        if (read?.isActive == true) { reconcileAgain = true; return }
        reconcileAgain = false
        load(1, 1)
    }

    fun older() {
        val current = state.value
        if (active && read?.isActive != true && current.hasMore) load(current.nextPage, current.nextPage)
    }

    private fun reconcile() {
        if (read?.isActive == true) { reconcileAgain = true; return }
        load(1, (state.value.nextPage - 1).coerceAtLeast(1))
    }

    private fun load(start: Int, end: Int) {
        val append = start > 1
        state.update { it.copy(refreshing = !append, loadingOlder = append,
            refreshError = if (append) it.refreshError else null, olderError = null) }
        read = scope.launch {
            try {
                val rows = mutableListOf<FeedEntry>()
                var page = start
                while (true) {
                    val result = api.timeline(page)
                    rows += result.rows.map(MoonRow::toEntry)
                    if (page == end || !result.hasMore) {
                        state.update { it.copy(entries = ((if (append) it.entries else emptyList()) + rows).distinctBy(FeedEntry::key),
                            nextPage = result.page + 1, hasMore = result.hasMore, refreshing = false, loadingOlder = false) }
                        lastLoadedAt = SystemClock.elapsedRealtime()
                        break
                    }
                    page++
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val message = homeFeedError(e, "清风明月加载失败")
                state.update { it.copy(refreshing = false, loadingOlder = false, refreshError = if (append) it.refreshError else message,
                    olderError = if (append) message else null) }
            }
            if (active && reconcileAgain) { reconcileAgain = false; reconcile() }
        }
    }
}

private fun MoonRow.toEntry() = FeedEntry(id, author, nickname, avatar,
    createdAt.toChatTimeLabel() + if (updatedAt != createdAt) " · 已编辑 ${updatedAt.toChatTimeLabel()}" else "", source, html)


