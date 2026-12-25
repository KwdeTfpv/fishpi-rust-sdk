package dev.fishpi.mobile.ui.components

import dev.fishpi.mobile.ui.theme.FishPiType
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import dev.fishpi.mobile.FishPiTheme
import dev.fishpi.mobile.LocalFishPiPalette
import dev.fishpi.mobile.ui.kit.fishPiPanel
import dev.fishpi.mobile.ui.kit.rememberReducedMotion
import dev.fishpi.mobile.ui.motion.fishClickable

@Composable
internal fun FloatingNoticePill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalFishPiPalette.current
    val shape = RoundedCornerShape(FishPiTheme.radiusField)
    val reducedMotion = rememberReducedMotion()
    Box(
        modifier = modifier
            .fishClickable(enabled = enabled, pressScale = if (reducedMotion) 1f else 0.97f, onClick = onClick)
            .minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fishPiPanel(
                    shape = shape,
                    containerColor = palette.surfaceElevated,
                    borderColor = palette.outlineStrong,
                    borderWidth = FishPiTheme.borderWidth,
                ),
        ) {
            Text(
                text = text,
                modifier = Modifier.padding(
                    horizontal = FishPiTheme.spacingControl,
                    vertical = FishPiTheme.spacingControl * 0.64f,
                ),
                color = if (enabled) palette.accent else palette.weakText,
                fontSize = FishPiType.Size.secondary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
