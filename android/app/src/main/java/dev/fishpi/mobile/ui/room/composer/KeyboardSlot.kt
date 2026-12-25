package dev.fishpi.mobile.ui.room.composer

import dev.fishpi.mobile.platform.ComposerHeightStore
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

private val MinimumKeyboardHeight = 220.dp
private val FallbackKeyboardHeight = 320.dp
private const val SettleDelayMillis = 320L

@Composable
fun rememberKeyboardSlotHeight(imeBottom: Dp, navBottom: Dp): Dp {
    val context = LocalContext.current
    val prefs = remember(context) { ComposerHeightStore(context) }
    var measured by remember(prefs) { mutableStateOf(prefs.heightDp.dp) }
    val current = (imeBottom - navBottom).coerceAtLeast(0.dp)
    LaunchedEffect(current, prefs) {
        if (current <= MinimumKeyboardHeight || current == measured) return@LaunchedEffect
        delay(SettleDelayMillis)
        measured = current
        prefs.heightDp = current.value
    }
    return if (measured > MinimumKeyboardHeight) measured else FallbackKeyboardHeight
}
