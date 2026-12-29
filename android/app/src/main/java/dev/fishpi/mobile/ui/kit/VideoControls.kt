package dev.fishpi.mobile.ui.kit

import android.content.Context
import android.view.LayoutInflater
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.TimeBar
import dev.fishpi.mobile.R
import dev.fishpi.mobile.ui.overlay.PlaybackSession
import dev.fishpi.mobile.ui.overlay.VideoTimeline
import java.util.Locale

internal object VideoColors {
    val canvas = Color.Black
    val foreground = Color.White
    val control = canvas.copy(alpha = 0.65f)
    val shade = canvas.copy(alpha = 0.85f)
    val buffered = foreground.copy(alpha = 0.55f)
    val remaining = foreground.copy(alpha = 0.22f)
}

internal fun videoTime(millis: Long): String {
    val seconds = millis.coerceAtLeast(0) / 1000
    val minutes = seconds / 60
    return if (minutes >= 60) String.format(Locale.ROOT, "%d:%02d:%02d", minutes / 60, minutes % 60, seconds % 60)
    else String.format(Locale.ROOT, "%02d:%02d", minutes, seconds % 60)
}

internal fun videoTimeBar(
    context: Context,
    session: PlaybackSession,
    preview: (Long?) -> Unit,
): DefaultTimeBar {
    val bar = LayoutInflater.from(context).inflate(R.layout.video_time_bar, null) as DefaultTimeBar
    bar.setPlayedColor(VideoColors.foreground.toArgb())
    bar.setScrubberColor(VideoColors.foreground.toArgb())
    bar.setBufferedColor(VideoColors.buffered.toArgb())
    bar.setUnplayedColor(VideoColors.remaining.toArgb())
    bar.setKeyTimeIncrement(10_000)
    bar.addListener(object : TimeBar.OnScrubListener {
        override fun onScrubStart(timeBar: TimeBar, position: Long) = preview(position)
        override fun onScrubMove(timeBar: TimeBar, position: Long) = preview(position)
        override fun onScrubStop(timeBar: TimeBar, position: Long, canceled: Boolean) {
            if (!canceled) session.seek(position)
            preview(null)
        }
    })
    return bar
}

internal fun DefaultTimeBar.renderTimeline(time: VideoTimeline, preview: Long?) {
    setDuration(time.duration)
    isEnabled = time.seekable
    setBufferedPosition(time.buffered)
    setPosition(preview ?: time.position)
}
