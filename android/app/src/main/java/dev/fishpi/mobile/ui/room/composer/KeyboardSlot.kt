package dev.fishpi.mobile.ui.room.composer

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val ComposerPrefsName = "fishpi.composer"
private const val KeyboardHeightKey = "keyboardHeightDp"
private val MinimumKeyboardHeight = 220.dp
private val FallbackKeyboardHeight = 320.dp
private const val SettleDelayMillis = 320L

@Composable
fun rememberKeyboardSlotHeight(imeBottom: Dp, navBottom: Dp): Dp {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(ComposerPrefsName, Context.MODE_PRIVATE) }
    var measured by remember(prefs) { mutableStateOf(prefs.getFloat(KeyboardHeightKey, 0f).dp) }
    val current = (imeBottom - navBottom).coerceAtLeast(0.dp)
    LaunchedEffect(current, prefs) {
        if (current <= MinimumKeyboardHeight || current == measured) return@LaunchedEffect
        delay(SettleDelayMillis)
        measured = current
        prefs.edit().putFloat(KeyboardHeightKey, current.value).apply()
    }
    return if (measured > MinimumKeyboardHeight) measured else FallbackKeyboardHeight
}
