package dev.fishpi.mobile

import android.os.Build
import android.view.accessibility.AccessibilityManager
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
import kotlinx.coroutines.launch

internal enum class FishPiNoticeType { Info, Success, Warning, Error, Activity, Points }

internal data class FishPiNotice(
    val message: String,
    val type: FishPiNoticeType,
    val avatarUrl: String,
    val id: Long,
    val title: String?,
    val onLocate: (() -> Unit)?,
) {
    val text get() = if (title == null) message else "$title\n$message"
}

internal const val FISHPI_NOTICE_MAX_VISIBLE = 3

internal object FishPiNoticeReducer {
    fun add(current: List<FishPiNotice>, notice: FishPiNotice): List<FishPiNotice> {
        val distinct = current.filterNot { old ->
            old.type == notice.type && old.onLocate == null && notice.onLocate == null &&
                (notice.type == FishPiNoticeType.Activity || old.text == notice.text && old.avatarUrl == notice.avatarUrl)
        }
        return (distinct + notice).takeLast(FISHPI_NOTICE_MAX_VISIBLE)
    }
}

internal object FishPiNotifier {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _notices = MutableStateFlow<List<FishPiNotice>>(emptyList())
    val notices: StateFlow<List<FishPiNotice>> = _notices.asStateFlow()
    private var nextId = 0L
    private val timers = mutableMapOf<Long, Job>()
    var accessibility: AccessibilityManager? = null

    fun show(
        message: String?,
        type: FishPiNoticeType = FishPiNoticeType.Info,
        durationMs: Long? = null,
        avatarUrl: String = "",
        title: String? = null,
        onLocate: (() -> Unit)? = null,
    ) {
        val text = message?.trim()?.takeIf(String::isNotEmpty) ?: return
        scope.launch {
            val notice = FishPiNotice(text, type, avatarUrl.trim(), ++nextId, title?.trim()?.ifEmpty { null }, onLocate)
            val duration = recommendedDuration(durationMs ?: readingDurationMs(notice))
            val next = FishPiNoticeReducer.add(_notices.value, notice)
            timers.keys.filter { id -> next.none { it.id == id } }.forEach { timers.remove(it)?.cancel() }
            _notices.value = next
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
            timers.values.forEach { it.cancel() }
            timers.clear()
            _notices.value = emptyList()
        }
    }

    private fun removeNow(id: Long) {
        timers.remove(id)?.cancel()
        _notices.value = _notices.value.filterNot { it.id == id }
    }

    fun success(message: String?) = show(message, FishPiNoticeType.Success)
    fun error(message: String?) = show(message, FishPiNoticeType.Error)

    private fun readingDurationMs(notice: FishPiNotice): Long {
        val floor = when {
            notice.type == FishPiNoticeType.Error -> 4_500L
            notice.title != null -> 3_500L
            else -> 2_200L
        }
        return (1_400L + notice.text.length * 90L).coerceIn(floor, 9_000L)
    }

    internal fun recommendedDuration(ms: Long): Long {
        val base = ms.coerceIn(1, Int.MAX_VALUE.toLong())
        val manager = accessibility ?: return base
        return if (Build.VERSION.SDK_INT >= 29) {
            val flags = AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_ICONS or AccessibilityManager.FLAG_CONTENT_CONTROLS
            manager.getRecommendedTimeoutMillis(base.toInt(), flags).toLong()
        } else if (manager.isTouchExplorationEnabled) base.coerceAtLeast(10_000L) else base
    }
}

@Composable
internal fun FishPiNotificationHost() = FeedbackHost()
