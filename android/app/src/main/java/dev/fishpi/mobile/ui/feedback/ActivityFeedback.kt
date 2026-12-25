package dev.fishpi.mobile.ui.feedback

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import dev.fishpi.mobile.FishPiNoticeType
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val GainDuration = 1_800L
internal val LocalActivityFeedback = staticCompositionLocalOf<ActivityFeedback?> { null }

internal class ActivityFeedback {
    var orb: ((Int) -> Unit)? = null

    fun show(gained: Int, signed: Boolean, roomVisible: Boolean) {
        val showOnOrb = orb.takeIf { roomVisible }
        if (gained > 0 && showOnOrb == null) {
            val message = if (signed) "今日已签到，活跃分 +$gained" else "活跃分 +$gained"
            FishPiNotifier.show(message, FishPiNoticeType.Activity, durationMs = if (signed) null else GainDuration)
            return
        }
        if (gained > 0) showOnOrb?.invoke(gained)
        if (signed) FishPiNotifier.success("今日已签到")
    }
}

@Composable
internal fun OrbGain(x: Float, y: Float, diameter: Float) {
    val feedback = LocalActivityFeedback.current ?: return
    if (!LocalWindowInfo.current.isWindowFocused) return
    var amount by remember { mutableIntStateOf(0) }
    DisposableEffect(feedback) {
        val receive: (Int) -> Unit = { amount += it }
        feedback.orb = receive
        onDispose { if (feedback.orb === receive) feedback.orb = null }
    }
    if (amount == 0) return
    val reduced = rememberReducedMotion()
    val rise = remember(amount, reduced) { Animatable(if (reduced) 1f else 0f) }
    val opacity = remember(amount, reduced) { Animatable(1f) }
    LaunchedEffect(amount, reduced) {
        val duration = FishPiNotifier.recommendedDuration(GainDuration)
        if (!reduced) rise.animateTo(1f, tween(FeedbackStyle.enterMs, easing = LinearOutSlowInEasing))
        delay(if (reduced) duration else duration - FeedbackStyle.enterMs - FeedbackStyle.exitMs)
        if (!reduced) opacity.animateTo(0f, tween(FeedbackStyle.exitMs))
        amount = 0
    }
    val label = "活跃分 +$amount"
    val colors = Kit.colors
    Text(
        "+$amount",
        modifier = Modifier.layout { measurable, constraints ->
            val text = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            val gap = KitSpacing.xs.toPx()
            val travel = KitSpacing.sm.toPx()
            val left = (x + (diameter - text.width) / 2).roundToInt()
            val above = y - gap - travel - text.height
            val top = if (above >= 0) above else y + diameter + gap
            layout(constraints.maxWidth, constraints.maxHeight) {
                text.placeRelative(left.coerceIn(0, constraints.maxWidth - text.width),
                    top.roundToInt().coerceIn(0, constraints.maxHeight - text.height))
            }
        }.graphicsLayer {
            translationY = (1f - rise.value) * KitSpacing.sm.toPx()
            alpha = opacity.value
        }.semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = label
        },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = colors.accent.readableOn(dev.fishpi.mobile.FishPiTheme.chatBackground, colors.onBg),
        maxLines = 1,
    )
}
