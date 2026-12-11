package dev.fishpi.mobile.ui.components

import dev.fishpi.mobile.ui.theme.FishPiType
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fishpi.mobile.FishPiPalette
import dev.fishpi.mobile.FishPiTheme
import dev.fishpi.mobile.LocalFishPiPalette
import dev.fishpi.mobile.LocalFishPiThemeTokens
import dev.fishpi.mobile.ui.kit.FishPiSurfaceTone
import dev.fishpi.mobile.ui.kit.fishPiPanel
import dev.fishpi.mobile.ui.kit.rememberReducedMotion
import dev.fishpi.mobile.ui.motion.fishClickable

internal object UiLayerTokens {
    const val ZPage = 0f
    const val ZControl = 10f
    const val ZFloating = 30f
    const val ZPanel = 50f
    const val ZDialog = 80f
    const val ZPreview = 100f
}

private fun pageBrushOf(palette: FishPiPalette): Brush {
    if (palette.wallpaperColors.size >= 4) {
        return Brush.linearGradient(
            colors = palette.wallpaperColors,
        )
    }
    return Brush.verticalGradient(
        listOf(
            palette.background,
            palette.chatBackground,
            palette.surface,
        ),
    )
}


@Composable
internal fun rememberUiPageBrush(): Brush {
    val palette = LocalFishPiPalette.current
    return remember(palette) { pageBrushOf(palette) }
}

@Composable
internal fun UiLayerScaffold(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(rememberUiPageBrush()),
        content = content,
    )
}

@Composable
internal fun ControlSurface(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(FishPiTheme.radiusField),
    contentPadding: PaddingValues = PaddingValues(
        horizontal = FishPiTheme.spacingControl,
        vertical = FishPiTheme.spacingControl * 0.75f,
    ),
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalFishPiPalette.current
    Box(
        modifier = modifier
            .fishPiPanel(
                shape = shape,
                containerColor = palette.surface,
                borderColor = palette.accent,
                borderWidth = FishPiTheme.borderWidth,
            ),
    ) {
        Box(Modifier.padding(contentPadding), content = content)
    }
}

@Composable
internal fun ContentCardSurface(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(FishPiTheme.spacingSection),
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(FishPiTheme.radiusBox)
    val reducedMotion = rememberReducedMotion()
    val clickableModifier = onClick?.let { Modifier.fishClickable(pressScale = if (reducedMotion) 1f else 0.97f, onClick = it) } ?: Modifier
    Box(
        modifier = modifier
            .fishPiPanel(
                shape = shape,
                tone = FishPiSurfaceTone.Elevated,
            )
            .then(clickableModifier),
    ) {
        Box(Modifier.padding(contentPadding), content = content)
    }
}

@Composable
internal fun ActionChipButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    leadingDot: Boolean = false,
) {
    val palette = LocalFishPiPalette.current
    val themeColors = LocalFishPiThemeTokens.current.colors
    val shape = RoundedCornerShape(FishPiTheme.radiusSelector)
    val reducedMotion = rememberReducedMotion()
    val bg = when {
        selected -> palette.accent
        enabled -> palette.surface
        else -> palette.surfaceContainer
    }
    val fg = when {
        selected -> themeColors.primaryContent
        enabled -> palette.onSurface
        else -> palette.weakText.copy(alpha = 0.62f)
    }
    Box(
        modifier = modifier
            .fishClickable(enabled = enabled, pressScale = if (reducedMotion) 1f else 0.97f, onClick = onClick)
            .minimumInteractiveComponentSize()
            .semantics { stateDescription = if (selected) "已选中" else "未选中" },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .clip(shape)
                .fishPiPanel(
                    shape = shape,
                    containerColor = bg,
                    borderColor = if (selected) fg else palette.outlineStrong,
                    borderWidth = FishPiTheme.borderWidth,
                )
                .padding(horizontal = FishPiTheme.spacingControl, vertical = FishPiTheme.spacingControl * 0.45f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FishPiTheme.spacingItem * 0.75f),
        ) {
            if (leadingDot) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (selected) fg.copy(alpha = 0.82f) else palette.accent.copy(alpha = 0.68f)),
                )
            }
            Text(text = text, color = fg, fontSize = FishPiType.Size.label, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun IconActionButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 38.dp,
    iconSize: Dp = 19.dp,
) {
    val palette = LocalFishPiPalette.current
    val shape = RoundedCornerShape(FishPiTheme.radiusField)
    val reducedMotion = rememberReducedMotion()
    Box(
        modifier = modifier
            .fishClickable(enabled = enabled, pressScale = if (reducedMotion) 1f else 0.97f, rippleBounded = false, onClick = onClick)
            .minimumInteractiveComponentSize()
            .semantics { stateDescription = if (selected) "已选中" else "未选中" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .clip(shape)
                .fishPiPanel(
                    shape = shape,
                    containerColor = if (selected) palette.accent.copy(alpha = 0.18f) else palette.surface,
                    borderColor = if (selected) palette.accent else palette.outlineStrong,
                    borderWidth = FishPiTheme.borderWidth,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = when {
                    !enabled -> palette.weakText.copy(alpha = 0.42f)
                    selected -> palette.accent
                    else -> palette.weakText
                },
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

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

@Composable
internal fun statusSuccessColor(): Color =
    FishPiTheme.success

