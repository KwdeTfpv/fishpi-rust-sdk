package dev.fishpi.mobile

import androidx.compose.runtime.Composable
import dev.fishpi.mobile.ui.feedback.FeedbackHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class FishPiNoticeType {
    Info,
    Success,
    Warning,
    Error,
}

internal data class FishPiNotice(
    val message: String,
    val type: FishPiNoticeType = FishPiNoticeType.Info,
    val durationMs: Long = 2_200L,
    val avatarUrl: String = "",
    val id: Long,
    val onLocate: (() -> Unit)? = null,
)

internal const val FISHPI_NOTICE_MAX_VISIBLE = 3

internal object FishPiNoticeReducer {
    fun add(current: List<FishPiNotice>, notice: FishPiNotice): List<FishPiNotice> {
        val next = current + notice
        return if (next.size > FISHPI_NOTICE_MAX_VISIBLE) {
            next.takeLast(FISHPI_NOTICE_MAX_VISIBLE)
        } else {
            next
        }
    }

    fun remove(current: List<FishPiNotice>, id: Long): List<FishPiNotice> =
        current.filterNot { it.id == id }
}

internal object FishPiNotifier {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _notices = MutableStateFlow<List<FishPiNotice>>(emptyList())
    val notices: StateFlow<List<FishPiNotice>> = _notices.asStateFlow()
    private val noticeIds = java.util.concurrent.atomic.AtomicLong()
    private val timers = mutableMapOf<Long, Job>()

    fun show(
        message: String?,
        type: FishPiNoticeType = FishPiNoticeType.Info,
        durationMs: Long? = null,
        avatarUrl: String = "",
        onLocate: (() -> Unit)? = null,
    ) {
        val text = message?.trim().orEmpty()
        if (text.isBlank()) return
        val duration = durationMs ?: readingDurationMs(text, type)
        val notice = FishPiNotice(
            message = text,
            type = type,
            durationMs = duration,
            avatarUrl = avatarUrl.trim(),
            id = noticeIds.incrementAndGet(),
            onLocate = onLocate,
        )
        scope.launch {
            _notices.update { FishPiNoticeReducer.add(it, notice) }
            timers[notice.id] = scope.launch {
                delay(duration)
                removeNow(notice.id)
            }
        }
    }

    fun dismiss(id: Long) {
        scope.launch { removeNow(id) }
    }

    fun clearVisible() {
        scope.launch {
            timers.values.forEach { it.cancel() }; timers.clear(); _notices.value = emptyList()
        }
    }

    private fun removeNow(id: Long) {
        timers.remove(id)?.cancel()
        _notices.update { FishPiNoticeReducer.remove(it, id) }
    }

    fun success(message: String?) = show(message, FishPiNoticeType.Success)

    fun error(message: String?) = show(message, FishPiNoticeType.Error)

    private fun readingDurationMs(text: String, type: FishPiNoticeType): Long {
        val floor = if (type == FishPiNoticeType.Error) 4_500L else 2_200L
        val estimated = 1_400L + text.length * 90L
        return estimated.coerceIn(floor, 9_000L)
    }
}

@Composable
internal fun FishPiNotificationHost() = FeedbackHost()
