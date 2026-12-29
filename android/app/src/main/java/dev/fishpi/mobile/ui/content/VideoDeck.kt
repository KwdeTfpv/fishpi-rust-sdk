package dev.fishpi.mobile.ui.content

import android.content.res.Configuration
import android.view.LayoutInflater
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.ui.PlayerView
import dev.fishpi.mobile.R
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.overlay.PlaybackSession
import dev.fishpi.mobile.ui.overlay.openSystemVideo
import kotlinx.coroutines.delay

@Composable
internal fun VideoDeck(src: String, borrowed: PlaybackSession?, dismiss: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var revision by remember { mutableIntStateOf(0) }
    val session = remember(src, borrowed, revision) {
        borrowed?.takeIf { !it.isReleased && it.source == src }
            ?: try { PlaybackSession(context, src) } catch (_: RuntimeException) { null }
    }
    if (session == null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("播放器初始化失败")
            KitTextAction("重试", { revision++ })
            KitTextAction("系统播放器", { context.openSystemVideo(src) })
            KitTextAction("返回", dismiss)
        }
        return
    }
    val gestures = remember(session, activity) { VideoGestures(session, activity) }
    DisposableEffect(session) {
        session.enterFullscreen(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose {
            gestures.restore()
            session.exitFullscreen()
        }
    }
    val state = session.status
    val controlsVisible = gestures.controlsVisible
    val paused = session.fullscreen && !state.wantsPlay
    LaunchedEffect(gestures, paused, state.ended, state.failed) {
        if (paused) {
            gestures.endBoost()
            gestures.reveal()
        }
    }
    var touching by remember(gestures) { mutableStateOf(false) }
    val busy = touching || gestures.tracking || gestures.preview != null || gestures.menu
    if (controlsVisible && state.playing && !busy) {
        val accessibility = LocalAccessibilityManager.current
        LaunchedEffect(gestures, gestures.interaction, accessibility) {
            val timeout = 4_000L
            delay(accessibility?.calculateRecommendedTimeoutMillis(timeout,
                containsIcons = true, containsText = true, containsControls = true) ?: timeout)
            gestures.hideControls()
        }
    }
    LaunchedEffect(gestures.feedback, gestures.interaction, gestures.tracking) {
        if (gestures.feedback != null && !gestures.tracking) {
            delay(850)
            gestures.feedback = null
        }
    }
    val close by rememberUpdatedState(dismiss)
    Box(Modifier.fillMaxSize().background(VideoColors.canvas).graphicsLayer { translationY = gestures.translation }
        .pointerInput(gestures) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touching = true
                try {
                    while (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }) Unit
                } finally {
                    touching = false
                }
            }
        }) {
        AndroidView(
            factory = { LayoutInflater.from(it).inflate(R.layout.video_surface, null) as PlayerView },
            modifier = Modifier.fillMaxSize(),
            update = { view ->
                if (view.player !== session.player) view.player = session.player
                view.keepScreenOn = state.wantsPlay
            },
            onRelease = { it.player = null; it.keepScreenOn = false },
        )
        Box(Modifier.fillMaxSize().videoGestures(gestures) { close() }.semantics {
            contentDescription = "视频画面"
            onClick(if (controlsVisible) "隐藏播放控制" else "显示播放控制") {
                gestures.tap(controlsVisible)
                true
            }
            customActions = listOf(CustomAccessibilityAction(state.action) { gestures.togglePlayback(); true })
        })
        VideoTopBar(gestures, dismiss)
        if (controlsVisible) VideoBottomBar(gestures, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun VideoTopBar(gestures: VideoGestures, dismiss: () -> Unit) {
    val context = LocalContext.current
    val session = gestures.session
    val state = session.status
    val visible = gestures.controlsVisible
    var buffering by remember(session) { mutableStateOf(false) }
    LaunchedEffect(state.buffering) {
        if (state.buffering) delay(350)
        buffering = state.buffering
    }
    val preview = gestures.preview
    val hint = when {
        state.failed -> VideoHint("播放失败 · 重试")
        preview != null -> gestures.seekHint(preview)
        gestures.feedback != null -> gestures.feedback
        buffering && state.buffering -> VideoHint("缓冲中")
        else -> null
    }
    if (!visible && hint == null) return
    val background = if (visible) Modifier.background(Brush.verticalGradient(
        listOf(VideoColors.shade, VideoColors.control, Color.Transparent))) else Modifier
    Row(Modifier.fillMaxWidth().then(background).padding(horizontal = KitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically) {
        if (visible) KitIconAction(KitIcons.Close, "退出全屏", dismiss, tint = VideoColors.foreground)
        Box(Modifier.weight(1f).heightIn(min = KitSpacing.touch), contentAlignment = Alignment.Center) {
            if (hint != null) {
                val retry = if (state.failed) Modifier.heightIn(min = KitSpacing.touch)
                    .clickable(role = Role.Button, onClickLabel = "重试", onClick = gestures::togglePlayback) else Modifier
                VideoBadge(hint, retry)
            }
        }
        if (visible) {
            KitIconAction(if (state.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                if (state.muted) "取消静音" else "静音", { gestures.reveal(); session.toggleMute() }, tint = VideoColors.foreground)
            KitIconAction(Icons.AutoMirrored.Filled.OpenInNew, "系统播放器", { context.openSystemVideo(session.source) }, tint = VideoColors.foreground)
        }
    }
}

@Composable
private fun VideoTransport(gestures: VideoGestures) {
    val session = gestures.session
    val state = session.status
    val seekable by remember(session) { derivedStateOf { session.timeline.seekable } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        if (seekable) KitIconAction(Icons.Default.Replay10, "快退 10 秒", { gestures.jump(false) }, tint = VideoColors.foreground)
        Box(Modifier.size(KitSpacing.touch).clip(CircleShape).background(VideoColors.foreground)
            .clickable(role = Role.Button, onClick = gestures::togglePlayback), contentAlignment = Alignment.Center) {
            val icon = when {
                state.failed || state.ended -> Icons.Default.Replay
                state.wantsPlay -> Icons.Default.Pause
                else -> Icons.Default.PlayArrow
            }
            Icon(icon, state.action, Modifier.size(KitSpacing.xl + KitSpacing.xs), tint = VideoColors.canvas)
        }
        if (seekable) KitIconAction(Icons.Default.Forward10, "快进 10 秒", { gestures.jump(true) }, tint = VideoColors.foreground)
    }
}

@Composable
private fun VideoBottomBar(gestures: VideoGestures, modifier: Modifier) {
    val session = gestures.session
    val state = session.status
    val time = session.timeline
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Column(modifier.fillMaxWidth().background(Brush.verticalGradient(
        0f to Color.Transparent, .25f to VideoColors.control, 1f to VideoColors.shade))
        .padding(start = KitSpacing.sm, end = KitSpacing.sm, bottom = KitSpacing.sm)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = KitSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            val style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
            Text(videoTime(gestures.preview ?: time.position), color = VideoColors.foreground, style = style, maxLines = 1)
            AndroidView(
                factory = { videoTimeBar(it, session, gestures::scrub) },
                modifier = Modifier.weight(1f).height(KitSpacing.touch),
                update = { it.renderTimeline(time, gestures.preview) },
            )
            val duration = if (time.duration > 0L) videoTime(time.duration) else "--:--"
            Text(duration, color = VideoColors.foreground, style = style, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (state.canChangeSpeed) SpeedMenu(gestures)
            }
            VideoTransport(gestures)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                KitIconAction(Icons.Default.ScreenRotation, if (landscape) "切换竖屏" else "切换横屏",
                    { gestures.rotate(landscape) }, tint = VideoColors.foreground)
            }
        }
    }
}

@Composable
private fun SpeedMenu(gestures: VideoGestures) {
    val session = gestures.session
    val speed = session.status.speed
    Box {
        Box(Modifier.sizeIn(minWidth = KitSpacing.touch, minHeight = KitSpacing.touch)
            .clickable(role = Role.Button, onClickLabel = "播放速度") { gestures.menu = true; gestures.reveal() },
            contentAlignment = Alignment.Center) {
            Text(speedLabel(speed), color = VideoColors.foreground, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        DropdownMenu(expanded = gestures.menu, onDismissRequest = { gestures.menu = false }) {
            for (value in listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f)) {
                DropdownMenuItem(
                    text = { Text(speedLabel(value)) },
                    trailingIcon = { if (value == speed) Icon(Icons.Default.Check, "当前倍速") },
                    onClick = {
                        session.setSpeed(value)
                        gestures.menu = false
                        gestures.reveal()
                        gestures.feedback = VideoHint(speedLabel(value))
                    },
                )
            }
        }
    }
}

private fun speedLabel(value: Float) = "${value.toString().removeSuffix(".0")}×"

@Composable
private fun VideoBadge(hint: VideoHint, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Row(Modifier.background(VideoColors.control, CircleShape)
            .padding(horizontal = KitSpacing.md, vertical = KitSpacing.xs)
            .clearAndSetSemantics { contentDescription = hint.description },
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(hint.text, color = VideoColors.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
            hint.icon?.let { Icon(it, null, Modifier.size(KitSpacing.lg), tint = VideoColors.foreground) }
        }
    }
}
