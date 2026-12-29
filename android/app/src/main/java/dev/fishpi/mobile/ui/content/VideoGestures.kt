package dev.fishpi.mobile.ui.content

import android.app.Activity
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.ui.kit.videoTime
import dev.fishpi.mobile.ui.overlay.PlaybackSession
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class VideoHint(val text: String, val icon: ImageVector? = null, val description: String = text)

internal class VideoGestures(val session: PlaybackSession, private val activity: Activity?) {
    private val originalOrientation = activity?.requestedOrientation
    private val originalBrightness = activity?.window?.attributes?.screenBrightness
    private val audio = activity?.getSystemService(AudioManager::class.java)
    private var normalSpeed: Float? = null
    private var origin = 0L
    private var startingLevel = 0f
    private var axis: Axis? = null
    private enum class Axis { Seek, Volume, Brightness, Dismiss }

    var controlsVisible by mutableStateOf(false)
        private set
    var menu by mutableStateOf(false)
    var interaction by mutableIntStateOf(0)
        private set
    var feedback by mutableStateOf<VideoHint?>(null)
    var preview by mutableStateOf<Long?>(null)
        private set
    var tracking by mutableStateOf(false)
        private set
    var translation by mutableFloatStateOf(0f)
        private set

    fun reveal() {
        controlsVisible = true
        interaction++
    }

    fun hideControls() {
        controlsVisible = false
        feedback = null
    }

    fun tap(wasVisible: Boolean) {
        if (tracking || preview != null || menu || wasVisible != controlsVisible) return
        if (wasVisible) hideControls() else reveal()
    }

    fun togglePlayback() {
        reveal()
        session.toggle()
    }

    fun jump(forward: Boolean) {
        val time = session.timeline
        interaction++
        if (!time.seekable) {
            feedback = VideoHint("暂不支持跳转")
            return
        }
        val target = (time.position + if (forward) 10_000L else -10_000L).coerceIn(0L, time.duration)
        session.seek(target)
        feedback = seekHint(target, forward)
    }

    fun scrub(position: Long?) {
        if (preview == null && position != null && axis == null) {
            origin = session.timeline.position
            feedback = null
        }
        if ((position == null) != (preview == null)) interaction++
        preview = position
    }

    fun seekHint(position: Long, forward: Boolean = position >= origin): VideoHint {
        val time = videoTime(position)
        return VideoHint(time, if (forward) Icons.Default.FastForward else Icons.Default.FastRewind,
            if (forward) "快进至 $time" else "快退至 $time")
    }

    fun boost() {
        val state = session.status
        if (!state.wantsPlay || !state.canChangeSpeed || normalSpeed != null) return
        normalSpeed = state.speed
        session.setSpeed(2f)
        feedback = VideoHint("2×", Icons.Default.FastForward, "临时两倍速播放")
        tracking = true
    }

    fun endBoost() {
        val speed = normalSpeed ?: return
        normalSpeed = null
        session.setSpeed(speed)
        tracking = false
        feedback = null
        interaction++
    }

    fun drag(start: Offset, delta: Offset, width: Float, height: Float) {
        if (axis == null) {
            axis = when {
                abs(delta.x) > abs(delta.y) -> Axis.Seek
                start.x < width / 3 -> Axis.Brightness
                start.x > width * 2 / 3 -> Axis.Volume
                else -> Axis.Dismiss
            }
            origin = session.timeline.position
            startingLevel = when (axis) {
                Axis.Brightness -> brightness()
                Axis.Volume -> volume()
                else -> 0f
            }
            tracking = true
            feedback = null
        }
        val level = (startingLevel - delta.y / (height * .8f)).coerceIn(0f, 1f)
        when (axis) {
            Axis.Seek -> {
                val time = session.timeline
                if (time.seekable) {
                    val range = time.duration.coerceAtMost(120_000L)
                    scrub((origin + (delta.x / width * range).toLong()).coerceIn(0L, time.duration))
                } else feedback = VideoHint("暂不支持跳转")
            }
            Axis.Volume -> feedback = adjustVolume(level)
            Axis.Brightness -> {
                val value = level.coerceAtLeast(.01f)
                setBrightness(value)
                val percent = "${(value * 100).roundToInt()}%"
                feedback = VideoHint(percent, Icons.Default.Brightness6, "亮度 $percent")
            }
            Axis.Dismiss -> translation = delta.y.coerceAtLeast(0f)
            null -> Unit
        }
    }

    fun finishDrag(commit: Boolean, threshold: Float): Boolean {
        if (axis == null) return false
        val dismiss = commit && axis == Axis.Dismiss && translation >= threshold
        if (axis == Axis.Seek) {
            if (commit) preview?.let(session::seek)
            preview = null
        }
        axis = null
        translation = 0f
        tracking = false
        interaction++
        return dismiss
    }

    fun rotate(landscape: Boolean) {
        reveal()
        if (activity == null || activity.isInMultiWindowMode) {
            feedback = VideoHint("当前窗口不能旋转")
            return
        }
        activity.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    fun restore() {
        endBoost()
        originalBrightness?.let(::setBrightness)
        if (activity != null && originalOrientation != null && activity.requestedOrientation != originalOrientation) {
            activity.requestedOrientation = originalOrientation
        }
    }

    private fun brightness(): Float {
        val window = activity?.window ?: return .5f
        return window.attributes.screenBrightness.takeIf { it >= 0f }
            ?: (Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f).coerceIn(0f, 1f)
    }

    private fun setBrightness(value: Float) {
        val window = activity?.window ?: return
        window.attributes = window.attributes.apply { screenBrightness = value }
    }

    private fun volume(): Float {
        val manager = audio ?: return 0f
        return manager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
            manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }

    private fun adjustVolume(level: Float): VideoHint {
        val manager = audio ?: return VideoHint("无法调节音量")
        if (manager.isVolumeFixed) return VideoHint("设备音量固定")
        val stream = AudioManager.STREAM_MUSIC
        val target = (manager.getStreamMaxVolume(stream) * level).roundToInt()
        return try {
            if (manager.getStreamVolume(stream) != target) manager.setStreamVolume(stream, target, 0)
            val percent = "${(volume() * 100).roundToInt()}%"
            val muted = session.status.muted
            val icon = if (muted || target == 0) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp
            VideoHint(if (muted) "静音 · $percent" else percent, icon,
                if (muted) "视频已静音，媒体音量 $percent" else "媒体音量 $percent")
        } catch (_: SecurityException) {
            VideoHint("系统限制音量调节")
        }
    }
}

internal fun Modifier.videoGestures(gestures: VideoGestures, dismiss: () -> Unit): Modifier =
    pointerInput(gestures) {
        var wasVisible = gestures.controlsVisible
        detectTapGestures(
            onTap = { gestures.tap(wasVisible) },
            onDoubleTap = {
                when {
                    it.x < size.width / 3f -> gestures.jump(false)
                    it.x > size.width * 2f / 3f -> gestures.jump(true)
                    else -> gestures.togglePlayback()
                }
            },
            onLongPress = { gestures.boost() },
            onPress = {
                wasVisible = gestures.controlsVisible
                try { tryAwaitRelease() } finally { gestures.endBoost() }
            },
        )
    }.pointerInput(gestures) {
        val threshold = 100.dp.toPx()
        var start = Offset.Zero
        var distance = Offset.Zero
        try {
            detectDragGestures(
                onDragStart = { start = it; distance = Offset.Zero },
                onDrag = { change, movement ->
                    change.consume()
                    distance += movement
                    gestures.drag(start, distance, size.width.toFloat(), size.height.toFloat())
                },
                onDragEnd = { if (gestures.finishDrag(true, threshold)) dismiss() },
                onDragCancel = { gestures.finishDrag(false, threshold) },
            )
        } finally {
            gestures.finishDrag(false, threshold)
        }
    }
