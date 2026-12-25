package dev.fishpi.mobile.feature.home

import android.os.SystemClock
import dev.fishpi.mobile.data.CheckinInfo
import dev.fishpi.mobile.data.HomeFeedAccount
import dev.fishpi.mobile.data.account.AccountFailure
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val DailyMaximum = 888
private const val ProgressIntervalMs = 60_000L
private const val ChatBatchMs = 3_000L
private const val RecheckMs = 2_000L
private val platformZone = ZoneId.of("Asia/Shanghai")
private val CheckinInfo.points get() = (liveness * DailyMaximum / 100).roundToInt()

private class ActivitySchedule {
    private var nextChat = 0L
    private var chatPending = false
    private var interactionAt = Long.MAX_VALUE
    private var recheckAt = Long.MAX_VALUE
    private var pollAt = 0L

    fun interaction(now: Long, chat: Boolean) {
        if (chat) chatPending = true
        interactionAt = minOf(interactionAt, if (chat) maxOf(now, nextChat) else now)
    }

    fun refresh() { pollAt = 0L }

    fun dueAt() = minOf(interactionAt, recheckAt, pollAt)

    fun begin(now: Long): Boolean {
        pollAt = Long.MAX_VALUE
        val triggered = interactionAt != Long.MAX_VALUE
        if (chatPending) nextChat = now + ChatBatchMs
        chatPending = false
        interactionAt = Long.MAX_VALUE
        recheckAt = Long.MAX_VALUE
        return triggered
    }

    fun finish(now: Long, triggered: Boolean, gained: Boolean, full: Boolean, missingBaseline: Boolean) {
        pollAt = minOf(pollAt, now + if (missingBaseline) 10_000L else ProgressIntervalMs)
        if (full) {
            interactionAt = Long.MAX_VALUE
            chatPending = false
        } else if (triggered && !gained) {
            recheckAt = now + RecheckMs
        }
    }
}

internal class ActivityProgress(
    private val api: HomeFeedAccount,
    private val scope: CoroutineScope,
    private val update: (CheckinInfo?) -> Unit,
    private val notify: (HomeEffect.Activity) -> Unit,
) {
    private var polling: Job? = null
    private var requests: Channel<Unit>? = null
    private var retryAt = 0L
    private var lastDay: LocalDate? = null
    private var previous: CheckinInfo? = null
    private var schedule = ActivitySchedule()

    fun setForeground(active: Boolean) {
        if (active == (polling != null)) return
        polling?.cancel()
        polling = null
        requests?.cancel()
        requests = null
        if (!active) return
        val events = Channel<Unit>(Channel.CONFLATED)
        requests = events
        schedule.refresh()
        polling = scope.launch {
            while (true) {
                val day = LocalDate.now(platformZone)
                if (lastDay != day) {
                    lastDay = day
                    previous = null
                    schedule = ActivitySchedule()
                    update(null)
                }
                val now = SystemClock.elapsedRealtime()
                val wait = maxOf(retryAt, schedule.dueAt()) - now
                if (wait > 0L) {
                    val midnight = day.plusDays(1).atStartOfDay(platformZone).toInstant().toEpochMilli()
                    withTimeoutOrNull(minOf(wait, midnight - System.currentTimeMillis())) { events.receive() }
                    continue
                }
                val triggered = schedule.begin(now)
                val before = previous
                val current = read()
                if (day != LocalDate.now(platformZone)) continue
                if (current != null) {
                    update(current)
                    if (before != null) report(before, current)
                    previous = current
                }
                schedule.finish(SystemClock.elapsedRealtime(), triggered,
                    gained = current != null && before != null && current.points > before.points,
                    full = current?.points == DailyMaximum, missingBaseline = previous == null)
            }
        }
    }

    fun interaction() = requestInteraction(chat = false)
    fun chatInteraction() = requestInteraction(chat = true)

    private fun requestInteraction(chat: Boolean) {
        if (previous?.points == DailyMaximum && lastDay == LocalDate.now(platformZone)) return
        schedule.interaction(SystemClock.elapsedRealtime(), chat)
        requests?.trySend(Unit)
    }

    fun refresh() {
        schedule.refresh()
        requests?.trySend(Unit)
    }

    private suspend fun read(): CheckinInfo? {
        return try {
            val current = api.checkin()
            require(current.liveness in 0.0..100.0)
            retryAt = 0L
            current
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = e as? AccountFailure
            val seconds = failure?.retryAfter ?: if (failure?.status in listOf(401, 403, 429)) 60L else 10L
            val now = SystemClock.elapsedRealtime()
            retryAt = now + seconds.coerceIn(4L, (Long.MAX_VALUE - now) / 1000L) * 1000L
            null
        }
    }

    private fun report(before: CheckinInfo, after: CheckinInfo) {
        val gained = after.points - before.points
        val signed = !before.checkedIn && after.checkedIn
        if (gained <= 0 && !signed) return
        notify(HomeEffect.Activity(gained.coerceAtLeast(0), signed))
    }
}
