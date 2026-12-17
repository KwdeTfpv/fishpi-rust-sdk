package dev.fishpi.mobile.ui.auth

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.R
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitPageColumn
import dev.fishpi.mobile.ui.kit.LocalGlobalWallpaper
import dev.fishpi.mobile.ui.kit.KitRadius
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitSurface
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.kit.fishPiPanel
import dev.fishpi.mobile.ui.kit.rememberReducedMotion

@Composable
internal fun AuthBackdrop(content: @Composable BoxScope.() -> Unit) {
    val colors = Kit.colors
    val wallpaper = LocalGlobalWallpaper.current
    Box(
        Modifier
            .fillMaxSize()
            .then(if (wallpaper) Modifier else Modifier.background(Brush.verticalGradient(listOf(colors.bg, lerp(colors.bg, colors.surface, 0.62f))))),
    ) {
        if (!wallpaper) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(560.dp)
                    .background(Brush.radialGradient(listOf(colors.accent.copy(alpha = 0.16f), Color.Transparent))),
            )
        }
        content()
    }
}

@Composable
internal fun AuthScaffold(
    title: String? = null,
    back: (() -> Unit)? = null,
    brand: Boolean = false,
    plain: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (plain) {
        KitSurface(Modifier.fillMaxSize(), color = Kit.pageBackground, contentColor = Kit.colors.onBg) {
            KitPageColumn {
                if (title != null) KitTopBar(title, back, brand = brand)
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Kit.sizes.page)
                        .padding(top = KitSpacing.lg, bottom = KitSpacing.xl),
                    verticalArrangement = Arrangement.spacedBy(KitSpacing.lg),
                    content = content,
                )
            }
        }
        return
    }
    AuthBackdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            if (title != null) KitTopBar(title, back, brand = brand)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Kit.sizes.page)
                    .padding(top = KitSpacing.lg, bottom = KitSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(KitSpacing.lg),
                content = content,
            )
        }
    }
}

@Composable
internal fun AuthBrandRow(modifier: Modifier = Modifier) {
    val colors = Kit.colors
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .background(colors.soft, CircleShape)
                .border(Kit.sizes.border, colors.outline.copy(alpha = 0.50f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_fishpi_logo),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(30.dp),
            )
        }
        Text("摸鱼派", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
    }
}

@Composable
internal fun AuthHeroLogo(modifier: Modifier = Modifier) {
    AuthHeroPlate(modifier) {
        Icon(
            painterResource(R.drawable.ic_fishpi_logo),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier.size(54.dp),
        )
    }
}

@Composable
internal fun AuthHeroIcon(icon: ImageVector, modifier: Modifier = Modifier) {
    AuthHeroPlate(modifier) {
        Icon(icon, contentDescription = null, tint = Kit.colors.accent, modifier = Modifier.size(46.dp))
    }
}

@Composable
private fun AuthHeroPlate(modifier: Modifier, content: @Composable () -> Unit) {
    val colors = Kit.colors
    val reduced = rememberReducedMotion()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val appear by animateFloatAsState(
        targetValue = if (shown || reduced) 1f else 0f,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "auth-hero",
    )
    Box(modifier.size(168.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .alpha(appear)
                .background(Brush.radialGradient(listOf(colors.accent.copy(alpha = 0.20f), Color.Transparent)), CircleShape),
        )
        Box(
            Modifier
                .size(126.dp)
                .alpha(appear)
                .background(colors.soft.copy(alpha = 0.60f), CircleShape)
                .border(Kit.sizes.border, colors.outline.copy(alpha = 0.50f), CircleShape),
        )
        Box(
            Modifier
                .size(92.dp)
                .graphicsLayer {
                    scaleX = 0.92f + 0.08f * appear
                    scaleY = scaleX
                    alpha = appear
                }
                .fishPiPanel(
                    shape = RoundedCornerShape(KitRadius.card),
                    containerColor = colors.surface,
                    borderColor = colors.outlineStrong,
                    borderWidth = Kit.sizes.border,
                ),
            contentAlignment = Alignment.Center,
        ) { content() }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-54).dp, y = 34.dp)
                .size(9.dp)
                .alpha(appear)
                .background(colors.accent, CircleShape),
        )
    }
}

@Composable
internal fun AuthSheet(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = KitSpacing.lg, vertical = KitSpacing.lg),
    spacing: Dp = KitSpacing.md,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Kit.colors
    Column(
        modifier
            .fillMaxWidth()
            .fishPiPanel(
                shape = RoundedCornerShape(KitRadius.card),
                containerColor = colors.surface,
                borderColor = colors.outlineStrong,
                borderWidth = Kit.sizes.border,
            )
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

@Composable
internal fun AuthNotice(text: String?, error: Boolean) {
    if (text.isNullOrBlank()) return
    val colors = Kit.colors
    val tint = if (error) colors.danger else colors.link
    Row(
        Modifier
            .fillMaxWidth()
            .fishPiPanel(
                shape = RoundedCornerShape(KitRadius.control),
                containerColor = tint.copy(alpha = 0.10f),
                borderColor = tint.copy(alpha = 0.45f),
                borderWidth = Kit.sizes.border,
            )
            .padding(horizontal = KitSpacing.md, vertical = KitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        Icon(
            if (error) KitIcons.ErrorOutline else KitIcons.Info,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text,
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = if (error) tint else colors.text,
        )
    }
}
