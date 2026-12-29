package dev.fishpi.mobile.ui.overlay

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.ancestors
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import dev.fishpi.mobile.FishPiNotifier

internal data class VideoStatus(
    val wantsPlay: Boolean = false,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val ended: Boolean = false,
    val failed: Boolean = false,
    val muted: Boolean = false,
    val speed: Float = 1f,
    val canChangeSpeed: Boolean = false,
) {
    val action: String get() = when {
        failed -> "重试"
        ended -> "重播"
        wantsPlay -> "暂停"
        else -> "播放"
    }
}

internal data class VideoTimeline(
    val position: Long = 0,
    val duration: Long = 0,
    val buffered: Long = 0,
    val seekable: Boolean = false,
)

internal class PlaybackSession(context: Context, val source: String) : Player.Listener {
    companion object {
        private var current: PlaybackSession? = null

        fun pauseCurrent() = current?.pause()

        fun pauseInlineIn(container: ViewGroup) {
            val active = current ?: return
            if (active.inlineView?.ancestors?.any { it === container } == true) active.pauseInline()
        }
    }

    val player = ExoPlayer.Builder(context.applicationContext).build().apply {
        setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        setHandleAudioBecomingNoisy(true)
        setMediaItem(MediaItem.fromUri(source))
    }
    var status by mutableStateOf(VideoStatus())
        private set
    var timeline by mutableStateOf(VideoTimeline())
        private set
    var isReleased = false
        private set
    var fullscreen by mutableStateOf(false)
        private set
    private var started = false
    private var inlineView: PlayerView? = null
    private var renderInline: (() -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick = Runnable { refresh() }

    init {
        player.addListener(this)
    }

    override fun onEvents(player: Player, events: Player.Events) = refresh()

    private fun refresh() {
        if (isReleased) return
        handler.removeCallbacks(tick)
        val ended = player.playbackState == Player.STATE_ENDED
        val failed = player.playerError != null
        val wantsPlay = player.playWhenReady && !ended && !failed
        val duration = player.duration.coerceAtLeast(0)
        status = VideoStatus(
            wantsPlay = wantsPlay,
            playing = player.isPlaying,
            buffering = wantsPlay && player.playbackState == Player.STATE_BUFFERING,
            ended = ended,
            failed = failed,
            muted = player.volume == 0f,
            speed = player.playbackParameters.speed,
            canChangeSpeed = player.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH),
        )
        timeline = VideoTimeline(
            position = player.currentPosition.coerceAtLeast(0),
            duration = duration,
            buffered = player.bufferedPosition.coerceAtLeast(0),
            seekable = !failed && duration > 0 && player.isCurrentMediaItemSeekable &&
                player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM),
        )
        if (!fullscreen) {
            inlineView?.keepScreenOn = wantsPlay
            renderInline?.invoke()
        }
        if (player.isPlaying || player.isLoading) handler.postDelayed(tick, 250)
    }

    fun play() {
        if (isReleased) return
        if (current !== this) current?.pause()
        current = this
        started = true
        if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
        refresh()
    }

    fun pause() {
        if (isReleased) return
        player.pause()
        refresh()
    }

    fun toggle() {
        if (status.wantsPlay) pause() else play()
    }

    fun seek(position: Long) {
        if (isReleased || !timeline.seekable) return
        if (status.ended) player.pause()
        player.seekTo(position.coerceIn(0, timeline.duration))
        refresh()
    }

    fun setSpeed(speed: Float) {
        if (!isReleased && status.canChangeSpeed) player.setPlaybackSpeed(speed)
    }

    fun toggleMute() {
        if (!isReleased) player.volume = if (player.volume == 0f) 1f else 0f
    }

    fun bindInline(view: PlayerView, render: () -> Unit) {
        inlineView = view
        renderInline = render
        if (!fullscreen) view.player = player
        refresh()
    }

    var onFullscreenClosed: (() -> Unit)? = null

    fun pauseInline() {
        if (!fullscreen && player.playWhenReady) pause()
    }

    fun unbindInline(view: PlayerView?) {
        if (inlineView != null && view !== inlineView) return
        inlineView?.player = null
        inlineView = null
        renderInline = null
        if (!fullscreen) release()
    }

    fun enterFullscreen(resumed: Boolean) {
        fullscreen = true
        inlineView?.let { it.player = null; it.keepScreenOn = false }
        if (!started && resumed) play() else if (!resumed) pause() else refresh()
    }

    fun exitFullscreen() {
        fullscreen = false
        clearHandoff()
        val view = inlineView
        if (view == null) {
            release()
        } else {
            view.player = player
            if (!view.isShown || !view.isAttachedToWindow) pause() else refresh()
        }
    }

    private fun clearHandoff() {
        onFullscreenClosed?.invoke()
        onFullscreenClosed = null
    }

    private fun release() {
        if (isReleased) return
        isReleased = true
        clearHandoff()
        if (current === this) current = null
        handler.removeCallbacks(tick)
        player.removeListener(this)
        player.release()
    }
}

internal fun Context.openSystemVideo(url: String) {
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        startActivity(intent)
        PlaybackSession.pauseCurrent()
    } catch (_: RuntimeException) {
        FishPiNotifier.error("无法打开系统播放器")
    }
}
