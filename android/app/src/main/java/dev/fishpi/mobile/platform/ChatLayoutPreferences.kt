package dev.fishpi.mobile.platform

import android.content.Context
import androidx.compose.ui.unit.IntOffset

internal class PluginFloatStore(context: Context) {
    private val prefs = context.getSharedPreferences("chat_plugin_float", Context.MODE_PRIVATE)

    var visible: Boolean
        get() = !prefs.getBoolean("hidden", false)
        set(value) { prefs.edit().putBoolean("hidden", !value).apply() }

    var offset: IntOffset?
        get() {
            val x = prefs.getInt("x", Int.MIN_VALUE)
            val y = prefs.getInt("y", Int.MIN_VALUE)
            if (x == Int.MIN_VALUE || y == Int.MIN_VALUE) return null
            if (x == 0 && y == 0) {
                prefs.edit().remove("x").remove("y").apply()
                return null
            }
            return IntOffset(x, y)
        }
        set(value) {
            if (value == null) prefs.edit().remove("x").remove("y").apply()
            else prefs.edit().putInt("x", value.x).putInt("y", value.y).apply()
        }
}

internal class ComposerHeightStore(context: Context) {
    private val prefs = context.getSharedPreferences("fishpi.composer", Context.MODE_PRIVATE)

    var heightDp: Float
        get() = prefs.getFloat("keyboardHeightDp", 0f)
        set(value) { prefs.edit().putFloat("keyboardHeightDp", value).apply() }
}

internal enum class LivenessDockSide {
    None,
    Left,
    Right,
}

internal data class LivenessOrbPosition(
    val x: Float,
    val y: Float,
    val dockSide: LivenessDockSide,
)

internal fun Context.readLivenessOrbPosition(
    positionKey: String,
    defaultX: Float,
    defaultY: Float,
): LivenessOrbPosition {
    val prefs = getSharedPreferences("fishpi-chat-liveness-orb", Context.MODE_PRIVATE)
    val key = positionKey.hashCode().toString()
    val side = runCatching {
        LivenessDockSide.valueOf(prefs.getString("${key}_side", LivenessDockSide.None.name).orEmpty())
    }.getOrDefault(LivenessDockSide.None)
    return LivenessOrbPosition(
        x = prefs.getFloat("${key}_x", defaultX),
        y = prefs.getFloat("${key}_y", defaultY),
        dockSide = side,
    )
}

internal fun Context.saveLivenessOrbPosition(
    positionKey: String,
    x: Float,
    y: Float,
    dockSide: LivenessDockSide,
) {
    val prefs = getSharedPreferences("fishpi-chat-liveness-orb", Context.MODE_PRIVATE)
    val key = positionKey.hashCode().toString()
    prefs.edit()
        .putFloat("${key}_x", x)
        .putFloat("${key}_y", y)
        .putString("${key}_side", dockSide.name)
        .apply()
}
