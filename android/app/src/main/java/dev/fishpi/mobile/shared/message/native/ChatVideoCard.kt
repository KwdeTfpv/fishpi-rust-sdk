package dev.fishpi.mobile.shared.message.native

import android.content.Context
import android.graphics.Rect
import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewTreeObserver
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.isVisible
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.PlayerView
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.R
import dev.fishpi.mobile.shared.content.safeWebSource
import dev.fishpi.mobile.ui.dp
import dev.fishpi.mobile.ui.kit.VideoColors
import dev.fishpi.mobile.ui.kit.renderTimeline
import dev.fishpi.mobile.ui.kit.videoTime
import dev.fishpi.mobile.ui.kit.videoTimeBar
import dev.fishpi.mobile.ui.overlay.PlaybackSession
import dev.fishpi.mobile.ui.overlay.VideoStatus
import dev.fishpi.mobile.ui.overlay.openSystemVideo

internal class ChatVideoHandoff {
    private var origin: Pair<String, Int>? = null
    private var active: PlaybackSession? = null

    fun track(key: Pair<String, Int>, session: PlaybackSession) {
        origin = key
        active = session
        session.onFullscreenClosed = {
            if (active === session) {
                origin = null
                active = null
            }
        }
    }

    fun find(key: Pair<String, Int>) = active?.takeIf { origin == key && it.fullscreen && !it.isReleased }
}

internal class ChatVideoCard(context: Context, private val theme: NativeMessageTheme) : FrameLayout(context) {
    private var session: PlaybackSession? = null
    private var surface: PlayerView? = null
    private var bar: DefaultTimeBar? = null
    private var preview: Long? = null
    private var hidden = false
    private var canExpand = false
    private var hideScheduled = false
    private val visibleArea = Rect()
    private val touch = context.dp(48)
    private val toggle = ImageView(context).apply {
        setImageResource(R.drawable.ic_video_play)
        background = controlBackground()
        scaleType = ImageView.ScaleType.CENTER
    }
    private val spinner = ProgressBar(context)
    private val message = label(theme.videoPlaceholderTextSizeSp)
    private val clock = label(theme.microTextSizeSp)
    private val mute = label(theme.labelTextSizeSp)
    private val external = icon(R.drawable.ic_video_open_external, "系统播放器")
    private val fullscreen = icon(R.drawable.ic_video_fullscreen, "全屏")
    private val hide = Runnable {
        hideScheduled = false
        hidden = true
        render()
    }

    init {
        background = roundRectDrawable(VideoColors.canvas.toArgb(), theme.radiusBoxDp * resources.displayMetrics.density)
        clipToOutline = true
        addView(toggle, LayoutParams(touch, touch, Gravity.CENTER))
        addView(spinner, LayoutParams(context.dp(32), context.dp(32), Gravity.CENTER))
        addView(message, LayoutParams(WRAP_CONTENT, touch, Gravity.CENTER))
        addView(clock, LayoutParams(WRAP_CONTENT, touch, Gravity.TOP or Gravity.START).apply { marginEnd = touch * 2 })
        addView(mute, LayoutParams(touch, touch, Gravity.TOP or Gravity.END).apply { marginEnd = touch })
        addView(external, LayoutParams(touch, touch, Gravity.TOP or Gravity.END))
        addView(fullscreen, LayoutParams(touch, touch, Gravity.BOTTOM or Gravity.END))
    }

    fun bind(url: String, returning: PlaybackSession?, onFullscreen: ((PlaybackSession) -> Unit)?) {
        val source = safeWebSource(url)
        canExpand = source != null && onFullscreen != null
        render()
        if (source == null) {
            toggle.isVisible = false
            external.isVisible = false
            message.text = "视频地址无效"
            message.isVisible = true
            return
        }
        fun withPlayer(action: (PlaybackSession) -> Unit) {
            reveal()
            val active = session ?: try {
                val borrowed = returning?.takeIf { it.fullscreen && !it.isReleased && it.source == source }
                attachPlayer(borrowed ?: PlaybackSession(context, source))
            } catch (_: RuntimeException) {
                releasePlayer()
                render()
                FishPiNotifier.error("播放器初始化失败，请重试或用系统播放器打开")
                return
            }
            action(active)
        }
        if (returning != null && returning.source == source) withPlayer { render() }
        setOnClickListener { withPlayer { it.toggle() } }
        mute.setOnClickListener { withPlayer { it.toggleMute() } }
        fullscreen.setOnClickListener { if (onFullscreen != null) withPlayer(onFullscreen) }
        external.setOnClickListener { context.openSystemVideo(source) }
    }

    private fun attachPlayer(active: PlaybackSession): PlaybackSession {
        session = active
        val view = LayoutInflater.from(context).inflate(R.layout.video_surface, this, false) as PlayerView
        surface = view
        addView(view, 0)
        bar = videoTimeBar(context, active) { position ->
            preview = position
            reveal()
            render()
        }.also {
            addView(it, LayoutParams(MATCH_PARENT, touch, Gravity.BOTTOM).apply { if (canExpand) marginEnd = touch })
        }
        active.bindInline(view, ::render)
        return active
    }

    private fun reveal() {
        hidden = false
        if (hideScheduled) removeCallbacks(hide)
        hideScheduled = false
    }

    private fun render() {
        val state = session?.status ?: VideoStatus()
        val time = session?.timeline
        if (!state.playing || preview != null || !isAttachedToWindow) reveal()
        else if (!hidden && !hideScheduled) hideScheduled = postDelayed(hide, 2800)
        contentDescription = "${state.action}视频"
        toggle.isVisible = !state.wantsPlay && !state.failed && !state.ended
        spinner.isVisible = state.buffering
        message.isVisible = state.failed || state.ended
        if (message.isVisible) message.text = if (state.failed) "播放失败 · 重试" else "重播"
        external.isVisible = !hidden
        fullscreen.isVisible = canExpand && (!hidden || time?.seekable != true)
        mute.isVisible = !hidden && session != null
        val soundAction = if (state.muted) "有声" else "静音"
        if (mute.text != soundAction) mute.text = soundAction
        clock.isVisible = !hidden && time != null && !state.failed
        if (time != null) {
            if (clock.isVisible) {
                val elapsed = videoTime(preview ?: time.position)
                val value = if (time.duration > 0) "$elapsed / ${videoTime(time.duration)}" else elapsed
                if (clock.text != value) clock.text = value
            }
            bar?.let {
                it.isVisible = time.duration > 0 && !state.failed
                it.renderTimeline(time, preview)
                if (hidden) it.hideScrubber(false) else it.showScrubber()
            }
        }
    }

    private val visibilityCheck = ViewTreeObserver.OnPreDrawListener {
        pauseIfClipped()
        true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(visibilityCheck)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(visibilityCheck)
        session?.pauseInline()
        reveal()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (!isVisible) session?.pauseInline()
    }

    fun pauseIfClipped() {
        val active = session ?: return
        if (active.status.wantsPlay && !active.fullscreen && !getGlobalVisibleRect(visibleArea)) active.pauseInline()
    }

    fun releasePlayer() {
        reveal()
        session?.unbindInline(surface)
        session = null
        surface?.let(::removeView)
        surface = null
        bar?.let(::removeView)
        bar = null
        preview = null
    }

    private fun controlBackground() = roundRectDrawable(VideoColors.control.toArgb(), touch.toFloat())

    private fun icon(resource: Int, label: String) = ImageButton(context).apply {
        contentDescription = label
        setImageResource(resource)
        background = controlBackground()
    }

    private fun label(size: Float) = TextView(context).apply {
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(VideoColors.foreground.toArgb())
        setPadding(context.dp(6), 0, context.dp(6), 0)
        background = controlBackground()
    }
}
