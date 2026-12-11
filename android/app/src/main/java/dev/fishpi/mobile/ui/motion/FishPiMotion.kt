package dev.fishpi.mobile.ui.motion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role

object FishPiMotion {
    const val durationFast = 120
    const val durationMedium = 180
    const val durationSlow = 240

    val easingStandard: Easing = FastOutSlowInEasing
    val easingDecelerate: Easing = LinearOutSlowInEasing // 入场：快进慢出
    val easingAccelerate: Easing = FastOutLinearInEasing // 出场：慢进快出
    val easingPress: Easing = CubicBezierEasing(0.2f, 0f, 0.2f, 1f)

    fun <T> tweenFast(easing: Easing = easingStandard): FiniteAnimationSpec<T> =
        tween(durationMillis = durationFast, easing = easing)

    fun <T> tweenMedium(easing: Easing = easingStandard): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMedium, easing = easing)

    fun <T> tweenSlow(easing: Easing = easingStandard): FiniteAnimationSpec<T> =
        tween(durationMillis = durationSlow, easing = easing)


    val enterOverlay: EnterTransition =
        fadeIn(tweenMedium(easingDecelerate)) +
            scaleIn(initialScale = 0.98f, animationSpec = tweenMedium(easingDecelerate))

    val exitOverlay: ExitTransition =
        fadeOut(tweenFast(easingAccelerate)) +
            scaleOut(targetScale = 0.98f, animationSpec = tweenFast(easingAccelerate))

    val enterBottomSheet: EnterTransition =
        slideInVertically(tweenMedium(easingDecelerate)) { it } +
            fadeIn(tweenMedium(easingDecelerate))

    val exitBottomSheet: ExitTransition =
        slideOutVertically(tweenFast(easingAccelerate)) { it } +
            fadeOut(tweenFast(easingAccelerate))

    val enterPush: EnterTransition =
        slideInHorizontally(tweenMedium(easingDecelerate)) { it } +
            fadeIn(tweenMedium(easingDecelerate))

    val exitPush: ExitTransition =
        slideOutHorizontally(tweenFast(easingAccelerate)) { it } +
            fadeOut(tweenFast(easingAccelerate))

    fun pushTransform(enteringDetail: Boolean): ContentTransform =
        if (enteringDetail) {
            (slideInHorizontally(tweenMedium(easingDecelerate)) { it } + fadeIn(tweenMedium(easingDecelerate)))
                .togetherWith(
                    slideOutHorizontally(tweenMedium(easingAccelerate)) { -it / 5 } +
                        fadeOut(tweenFast(easingAccelerate)),
                )
        } else {
            (slideInHorizontally(tweenMedium(easingDecelerate)) { -it / 5 } + fadeIn(tweenMedium(easingDecelerate)))
                .togetherWith(
                    slideOutHorizontally(tweenMedium(easingAccelerate)) { it } +
                        fadeOut(tweenFast(easingAccelerate)),
                )
        }
}

fun Modifier.fishClickable(
    enabled: Boolean = true,
    role: Role? = null,
    onClickLabel: String? = null,
    pressScale: Float = 0.97f,
    rippleBounded: Boolean = true,
    rippleColor: Color = Color.Unspecified,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && pressScale != 1f) pressScale else 1f,
        animationSpec = FishPiMotion.tweenFast(FishPiMotion.easingPress),
        label = "fishClickableScale",
    )
    this
        .then(
            if (pressScale != 1f) {
                Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
            } else {
                Modifier
            },
        )
        .clickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = rippleBounded, color = rippleColor),
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = onClick,
        )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.fishCombinedClickable(
    enabled: Boolean = true,
    role: Role? = null,
    pressScale: Float = 1f,
    rippleBounded: Boolean = true,
    rippleColor: Color = Color.Unspecified,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && pressScale != 1f) pressScale else 1f,
        animationSpec = FishPiMotion.tweenFast(FishPiMotion.easingPress),
        label = "fishCombinedClickableScale",
    )
    this
        .then(
            if (pressScale != 1f) {
                Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
            } else {
                Modifier
            },
        )
        .combinedClickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = rippleBounded, color = rippleColor),
            enabled = enabled,
            role = role,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}
