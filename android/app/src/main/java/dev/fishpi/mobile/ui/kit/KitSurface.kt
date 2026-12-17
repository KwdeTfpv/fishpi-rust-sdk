package dev.fishpi.mobile.ui.kit

import android.graphics.drawable.ColorDrawable
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

internal object KitElevation {
    val control = 3.dp
    val card = 12.dp
    val floating = 26.dp
}

internal object KitRadius {
    val control: Dp @Composable get() = dev.fishpi.mobile.FishPiTheme.radiusControl
    val tile: Dp @Composable get() = dev.fishpi.mobile.FishPiTheme.radiusTile
    val card: Dp @Composable get() = dev.fishpi.mobile.FishPiTheme.radiusCard
    val hero: Dp @Composable get() = dev.fishpi.mobile.FishPiTheme.radiusHero
}

@Composable
internal fun KitSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(KitRadius.control),
    color: Color = Kit.colors.surface,
    contentColor: Color = Kit.colors.text,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (onClick != null) {
        Surface(onClick = onClick, enabled = enabled, modifier = modifier, shape = shape, color = color, contentColor = contentColor, tonalElevation = tonalElevation, shadowElevation = shadowElevation, border = border) { content() }
    } else {
        Surface(modifier = modifier, shape = shape, color = color, contentColor = contentColor, tonalElevation = tonalElevation, shadowElevation = shadowElevation, border = border) { content() }
    }
}

@Composable
internal fun KitCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(KitRadius.card),
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    padding: PaddingValues = PaddingValues(Kit.sizes.section),
    spacing: Dp = Kit.sizes.item,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Kit.colors
    val interaction = if (onClick != null) {
        Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
    } else Modifier
    Box(
        modifier
            .fishPiPanel(
                shape = shape,
                containerColor = colors.surface,
                borderColor = colors.outlineStrong,
                borderWidth = 0.dp,
            )
            .then(interaction),
    ) {
        Column(
            Modifier.padding(padding),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

@Composable
internal fun KitIconTile(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    shape: Shape = RoundedCornerShape(KitRadius.tile),
    filled: Boolean = false,
    flat: Boolean = false,
    contentDescription: String? = null,
    onClick: (() -> Unit)? = null,
) {
    if (onClick != null) {
        Box(
            modifier
                .clickable(role = Role.Button, onClick = onClick)
                .minimumInteractiveComponentSize(),
            contentAlignment = Alignment.Center,
        ) {
            KitIconTileBody(icon, tint, size, shape, filled, flat, contentDescription)
        }
        return
    }
    KitIconTileBody(icon, tint, size, shape, filled, flat, contentDescription)
}

@Composable
private fun KitIconTileBody(
    icon: ImageVector,
    tint: Color,
    size: Dp,
    shape: Shape,
    filled: Boolean,
    flat: Boolean,
    contentDescription: String?,
) {
    Box(
        Modifier
            .size(size)
            .then(
                if (filled) {
                    Modifier.background(tint.copy(alpha = 0.14f), shape)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(size * if (filled) 0.48f else 0.56f))
    }
}

@Composable
internal fun KitBadge(text: String, tint: Color = Kit.colors.accent, filled: Boolean = false, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(minOf(Kit.sizes.selector, 8.dp))
    Box(
        modifier
            .clip(shape)
            .background(if (filled) tint else tint.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (filled) Kit.colors.primaryText else tint,
            maxLines = 1,
        )
    }
}

@Composable
internal fun KitStatBadge(icon: ImageVector, text: String, contentLabel: String, modifier: Modifier = Modifier) {
    val ink = Kit.colors.muted
    val described = modifier.semantics { contentDescription = "$contentLabel $text" }
    Row(
        described
            .clip(RoundedCornerShape(minOf(Kit.sizes.selector, 999.dp)))
            .background(Kit.colors.soft)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
        Text(text, style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = ink, maxLines = 1)
    }
}

@Composable
internal fun KitHairline(modifier: Modifier = Modifier, startIndent: Dp = 0.dp, endIndent: Dp = 0.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = startIndent, end = endIndent)
            .height(Kit.sizes.border)
            .background(Kit.colors.outlineStrong.copy(alpha = 0.45f)),
    )
}

@Composable
internal fun KitStatPill(label: String, value: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(minOf(Kit.sizes.selector, 16.dp))
    Column(
        modifier
            .fishPiPanel(
                shape = shape,
                containerColor = Kit.colors.surface,
                borderColor = Kit.colors.outlineStrong,
                borderWidth = Kit.sizes.border,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(value, style = androidx.compose.material3.MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Kit.colors.text, maxLines = 1)
        Text(label, style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = Kit.colors.muted, maxLines = 1)
    }
}

@Composable
internal fun KitAvatarRing(size: Dp = 56.dp, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape((size + 6.dp) / 2)
    Box(
        Modifier
            .size(size + 6.dp)
            .fishPiPanel(
                shape = shape,
                containerColor = Kit.colors.surface,
                borderColor = Kit.colors.outlineStrong,
                borderWidth = Kit.sizes.border,
            )
            .padding(2.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}


@Composable
internal fun KitPage(
    modifier: Modifier = Modifier,
    background: Color = Kit.colors.bg,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val fill = if (background == Kit.colors.bg) Kit.pageBackground else background
    Box(
        modifier.fillMaxSize().background(fill).safeDrawingPadding(),
        contentAlignment = contentAlignment,
        content = content,
    )
}

@Composable
internal fun KitPageColumn(
    modifier: Modifier = Modifier,
    background: Color = Kit.colors.bg,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    KitPage(background = background, modifier = modifier) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            content = content,
        )
    }
}

@Composable
internal fun KitPage(
    modifier: Modifier = Modifier,
    background: Brush,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier.fillMaxSize().background(background).safeDrawingPadding(),
        contentAlignment = contentAlignment,
        content = content,
    )
}

@Composable
internal fun KitPageBox(
    modifier: Modifier = Modifier,
    background: Color = Kit.colors.bg,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) = KitPage(modifier, background, contentAlignment, content)

@Composable
internal fun KitPageBox(
    modifier: Modifier = Modifier,
    background: Brush,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) = KitPage(modifier, background, contentAlignment, content)
