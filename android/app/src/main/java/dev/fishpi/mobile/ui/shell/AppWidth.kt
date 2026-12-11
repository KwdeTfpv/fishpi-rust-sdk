package dev.fishpi.mobile.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity

internal enum class AppWidth {
    Compact,
    Medium,
    Expanded,
}

@Composable
internal fun rememberAppWidth(): AppWidth {
    val configuration = LocalConfiguration.current
    val fontScale = LocalDensity.current.fontScale
    val effectiveWidth = configuration.screenWidthDp / fontScale
    return when {
        effectiveWidth >= 720f -> AppWidth.Expanded
        effectiveWidth >= 350f -> AppWidth.Medium
        else -> AppWidth.Compact
    }
}
