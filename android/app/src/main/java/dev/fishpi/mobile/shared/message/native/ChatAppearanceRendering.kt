package dev.fishpi.mobile.shared.message.native

import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun dp(value: Int, density: Float): Int = (value * density).roundToInt()

internal fun dp(value: Float, density: Float): Int = (value * density).roundToInt()

internal fun colorAlpha(color: Int, fraction: Float): Int = Color.argb(
    (Color.alpha(color) * fraction).roundToInt(),
    Color.red(color),
    Color.green(color),
    Color.blue(color),
)

internal fun cornerRadii(
    smallDp: Float,
    largeDp: Float,
    smallAtTopLeft: Boolean,
    density: Float,
): FloatArray {
    val small = smallDp * density
    val large = largeDp * density
    return if (smallAtTopLeft) {
        floatArrayOf(small, small, large, large, large, large, large, large)
    } else {
        floatArrayOf(large, large, small, small, large, large, large, large)
    }
}

internal fun angleLinearGradient(
    centerX: Float,
    centerY: Float,
    width: Float,
    height: Float,
    angleDegrees: Float,
    colors: IntArray,
    positions: FloatArray?,
): LinearGradient {
    val radians = Math.toRadians(angleDegrees.toDouble())
    val dx = sin(radians).toFloat()
    val dy = -cos(radians).toFloat()
    val half = (abs(width * dx) + abs(height * dy)) / 2f
    return LinearGradient(
        centerX - dx * half,
        centerY - dy * half,
        centerX + dx * half,
        centerY + dy * half,
        colors,
        positions,
        Shader.TileMode.CLAMP,
    )
}

internal fun roundRectDrawable(color: Int, radiusPx: Float): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusPx
    }
