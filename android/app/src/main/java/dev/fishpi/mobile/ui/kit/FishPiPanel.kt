package dev.fishpi.mobile.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.FishPiTheme

internal enum class FishPiSurfaceTone { Base, Elevated, Floating, Sheet }

@Composable
internal fun FishPiSurfaceTone.containerColor(): Color = when (this) {
    FishPiSurfaceTone.Base -> FishPiTheme.surface
    FishPiSurfaceTone.Elevated -> FishPiTheme.surfaceElevated
    FishPiSurfaceTone.Floating -> FishPiTheme.surfaceContainer
    FishPiSurfaceTone.Sheet -> FishPiTheme.surface
}

@Composable
internal fun Modifier.fishPiPanel(
    shape: Shape,
    tone: FishPiSurfaceTone? = null,
    containerColor: Color? = null,
    borderColor: Color? = null,
    borderWidth: Dp? = null,
): Modifier {
    val fill = containerColor ?: tone?.containerColor() ?: Color.Transparent
    val stroke = borderColor ?: FishPiTheme.outlineStrong
    val width = borderWidth ?: if (tone != null) FishPiTheme.borderWidth else 0.dp
    return clip(shape)
        .background(fill)
        .then(if (width > 0.dp) Modifier.border(width, stroke, shape) else Modifier)
}
