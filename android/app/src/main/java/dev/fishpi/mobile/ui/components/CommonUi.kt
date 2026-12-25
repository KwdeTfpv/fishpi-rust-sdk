package dev.fishpi.mobile.ui.components

import dev.fishpi.mobile.*
import dev.fishpi.mobile.ui.motion.fishClickable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitRadius
import dev.fishpi.mobile.ui.kit.FishPiSurfaceTone
import dev.fishpi.mobile.ui.kit.rememberReducedMotion
import dev.fishpi.mobile.ui.kit.fishPiPanel

@Composable
internal fun FishPiPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    compact: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val buttonShape = RoundedCornerShape(if (compact) FishPiTheme.radiusField * 0.78f else FishPiTheme.radiusField)
    val reducedMotion = rememberReducedMotion()
    val targetContainer = when {
        danger -> MaterialTheme.colorScheme.errorContainer
        else -> containerColor ?: MaterialTheme.colorScheme.primaryContainer
    }
    val targetContent = when {
        danger -> MaterialTheme.colorScheme.onErrorContainer
        else -> contentColor ?: MaterialTheme.colorScheme.onPrimaryContainer
    }
    Box(
        modifier = modifier
            .fishClickable(enabled = enabled, pressScale = if (reducedMotion) 1f else 0.97f, onClick = onClick)
            .minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .clip(buttonShape)
                .fishPiPanel(
                    shape = buttonShape,
                    containerColor = if (enabled) targetContainer else FishPiTheme.surfaceContainer,
                    borderColor = FishPiTheme.outlineStrong,
                    borderWidth = FishPiTheme.borderWidth,
                )
                .padding(
                    horizontal = if (compact) FishPiTheme.spacingControl else FishPiTheme.spacingControl + 4.dp,
                    vertical = if (compact) 5.dp else 7.dp,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = if (enabled) targetContent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.46f),
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
internal fun Modifier.fishPiChatWallpaper(): Modifier {
    val colors = LocalFishPiPalette.current.wallpaperColors
    return if (colors.size <= 1) {
        background(colors.firstOrNull() ?: MaterialTheme.colorScheme.surface)
    } else {
        background(softPageBrush(colors))
    }
}

@Composable
private fun softPageBrush(colors: List<Color> = LocalFishPiPalette.current.wallpaperColors): Brush {
    val base = colors.ifEmpty { listOf(MaterialTheme.colorScheme.background) }
    return Brush.verticalGradient(
        listOf(
            base.first().copy(alpha = 0.96f),
            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
            base.last().copy(alpha = 0.92f),
            MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
        ),
    )
}

@Composable
internal fun LoadingScreen(message: String, showLogo: Boolean = true) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(softPageBrush()),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(FishPiTheme.spacingSection),
            modifier = Modifier.padding(horizontal = FishPiTheme.spacingPage + FishPiTheme.spacingSection),
        ) {
            if (showLogo) {
                FishPiBrandLoadingLogo()
            } else {
                SoftIllustrationGlyph()
            }
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            LoadingDots()
        }
    }
}

@Composable
internal fun FishPiBrandLoadingLogo() {
    Box(
        modifier = Modifier
            .size(76.dp)
            .clip(RoundedCornerShape(FishPiTheme.radiusBox))
            .fishPiPanel(
                shape = RoundedCornerShape(FishPiTheme.radiusBox),
                tone = FishPiSurfaceTone.Elevated,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_fishpi_logo),
            contentDescription = "摸鱼派",
            modifier = Modifier.size(50.dp),
        )
    }
}

@Composable
private fun LoadingDots() {
    val transition = rememberInfiniteTransition(label = "loading-dots")
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val delay = index * 130
            val progress = transition.animateFloat(
                initialValue = 0.42f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = keyframes {
                        durationMillis = 980
                        0.42f at 0
                        0.42f at delay
                        1f at delay + 180
                        0.42f at delay + 360
                        0.42f at 980
                    },
                ),
                label = "loading-dot-$index",
            )
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        alpha = progress.value
                        scaleX = 0.82f + progress.value * 0.18f
                        scaleY = 0.82f + progress.value * 0.18f
                        translationY = -(progress.value - 0.42f) * 5f
                    }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
internal fun ErrorState(message: String, onRetry: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(FishPiTheme.spacingPage),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FishPiTheme.radiusBox + 10.dp))
                .fishPiPanel(
                    shape = RoundedCornerShape(FishPiTheme.radiusBox + 10.dp),
                    containerColor = FishPiTheme.surfaceElevated,
                    borderColor = FishPiTheme.error,
                    borderWidth = FishPiTheme.borderWidth,
                )
                .padding(FishPiTheme.spacingSection),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(FishPiTheme.spacingItem),
        ) {
            SoftIllustrationGlyph(color = MaterialTheme.colorScheme.error.copy(alpha = 0.32f))
            Text(text = message, color = MaterialTheme.colorScheme.error)
            FishPiPillButton(text = "重试", onClick = onRetry)
        }
    }
}

@Composable
private fun SoftIllustrationGlyph(
    color: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
) {
    val shape = RoundedCornerShape(KitRadius.control)
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(shape)
            .border(1.dp, Kit.colors.outlineStrong, shape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
    }
}
