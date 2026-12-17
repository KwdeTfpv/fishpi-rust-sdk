package dev.fishpi.mobile.ui.kit

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fishpi.mobile.LocalFishPiPalette
import dev.fishpi.mobile.R
import dev.fishpi.mobile.LocalFishPiThemeTokens
import kotlin.math.max
import kotlin.math.min

internal object KitSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 10.dp
    val lg = 16.dp
    val xl = 24.dp
    val touch = 48.dp
    val top = 56.dp
    val bottom = 64.dp
}

internal data class KitColors(
    val bg: Color,
    val surface: Color,
    val soft: Color,
    val raised: Color,
    val outline: Color,
    val outlineStrong: Color = outline,
    val text: Color,
    val muted: Color,
    val link: Color,
    val quote: Color,
    val incoming: Color,
    val outgoing: Color,
    val accent: Color,
    val success: Color,
    val danger: Color,
    val warm: Color,
    val cool: Color,
    val primaryText: Color,
    val primaryFill: Boolean,
    val onBg: Color,
    val onRaised: Color,
)

internal data class KitDimensions(
    val page: Dp,
    val section: Dp,
    val item: Dp,
    val control: Dp,
    val card: Dp,
    val field: Dp,
    val selector: Dp,
    val shell: Dp,
    val border: Dp,
    val borderOpacity: Float,
    val depth: Dp,
)

private val LocalKitColors = staticCompositionLocalOf<KitColors> { error("KitTheme is missing") }
private val LocalKitDimensions = staticCompositionLocalOf<KitDimensions> { error("KitTheme is missing") }
internal val LocalGlobalWallpaper = staticCompositionLocalOf<Boolean> { false }

internal object Kit {
    val colors: KitColors @Composable @ReadOnlyComposable get() = LocalKitColors.current
    val pageBackground: Color @Composable @ReadOnlyComposable get() = if (LocalGlobalWallpaper.current) Color.Transparent else LocalKitColors.current.bg
    val sizes: KitDimensions @Composable @ReadOnlyComposable get() = LocalKitDimensions.current
}

@Composable
internal fun KitTheme(content: @Composable () -> Unit) {
    val palette = LocalFishPiPalette.current
    val tokens = LocalFishPiThemeTokens.current
    val choices = listOf(palette.onSurface, palette.background, palette.surface, palette.surfaceElevated)
    fun ratio(fg: Color, bg: Color): Float {
        val a = fg.compositeOver(bg).luminance() + 0.05f
        val b = bg.luminance() + 0.05f
        return max(a, b) / min(a, b)
    }
    fun fallback(bg: Color): Color = if (bg.luminance() < 0.5f) Color.White else Color.Black
    fun readable(fg: Color, bg: Color): Color {
        if (ratio(fg, bg) >= 4.5f) return fg
        val best = choices.maxBy { ratio(it, bg) }
        return if (ratio(best, bg) >= 4.5f) best else fallback(bg)
    }
    val primaryText = run {
        val best = choices.maxBy { ratio(it, palette.accent) }
        if (ratio(best, palette.accent) >= 4.5f) best else fallback(palette.accent)
    }
    val colors = KitColors(
        bg = palette.background,
        surface = palette.surface,
        soft = palette.surfaceContainer,
        raised = palette.surfaceElevated,
        outline = palette.outline,
        outlineStrong = palette.outlineStrong,
        text = readable(palette.onSurface, palette.surface),
        muted = readable(palette.weakText, palette.surface),
        link = readable(palette.linkText, palette.surface),
        quote = palette.quoteBackground,
        incoming = palette.incomingBubble,
        outgoing = palette.outgoingBubble,
        accent = palette.accent,
        success = palette.toolGallery,
        danger = palette.toolRedPacket,
        warm = readable(palette.toolRedPacket, palette.surface),
        cool = readable(palette.toolCamera, palette.surface),
        primaryText = primaryText,
        primaryFill = ratio(primaryText, palette.accent) >= 4.5f,
        onBg = readable(palette.onSurface, palette.background),
        onRaised = readable(palette.onSurface, palette.surfaceElevated),
    )
    val sizes = KitDimensions(
        page = tokens.spacing.page.dp,
        section = tokens.spacing.section.dp,
        item = tokens.spacing.item.dp,
        control = tokens.spacing.control.dp,
        card = tokens.radius.box.dp,
        field = tokens.radius.field.dp,
        selector = tokens.radius.selector.dp,
        shell = tokens.radius.shell.dp,
        border = tokens.border.width.dp,
        borderOpacity = tokens.border.opacity,
        depth = (tokens.depth.level * 8).dp,
    )
    CompositionLocalProvider(
        LocalKitColors provides colors,
        LocalKitDimensions provides sizes,
        LocalContentColor provides colors.onBg,
    ) {
        val base = MaterialTheme.typography
        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme.copy(
                background = colors.bg,
                onBackground = colors.onBg,
                surface = colors.surface,
                onSurface = colors.text,
                onSurfaceVariant = colors.muted,
                surfaceContainer = colors.raised,
                primary = if (colors.primaryFill) colors.accent else colors.link,
                onPrimary = if (colors.primaryFill) primaryText else colors.surface,
                outline = colors.outlineStrong,
                outlineVariant = colors.outline,
                error = readable(colors.danger, colors.surface),
            ),
            typography = base.copy(
                headlineMedium = base.headlineMedium.copy(fontSize = 28.sp, lineHeight = 36.sp),
                headlineSmall = base.headlineSmall.copy(fontSize = 22.sp, lineHeight = 30.sp),
                titleLarge = base.titleLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
                titleMedium = base.titleMedium.copy(fontSize = 17.sp, lineHeight = 24.sp),
                bodyLarge = base.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp),
                bodyMedium = base.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
                bodySmall = base.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                labelLarge = base.labelLarge.copy(fontSize = 13.sp, lineHeight = 18.sp),
                labelMedium = base.labelMedium.copy(fontSize = 12.sp, lineHeight = 18.sp),
                labelSmall = base.labelSmall.copy(fontSize = 11.sp, lineHeight = 16.sp),
            ),
            shapes = MaterialTheme.shapes.copy(
                small = RoundedCornerShape(sizes.selector),
                medium = RoundedCornerShape(sizes.field),
                large = RoundedCornerShape(sizes.card),
            ),
            content = content,
        )
    }
}

@Composable
internal fun KitTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    brand: Boolean = false,
    statusBarInset: Boolean = false,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val row: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (statusBarInset) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
                .heightIn(min = 56.dp)
                .padding(horizontal = Kit.sizes.page, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            if (onBack != null) {
                KitIconAction(KitIcons.ChevronLeft, "返回", onBack)
            }
            if (brand) Icon(painterResource(R.drawable.ic_fishpi_logo), contentDescription = null, modifier = Modifier.size(26.dp), tint = Color.Unspecified)
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
                    fontWeight = FontWeight.SemiBold,
                    color = Kit.colors.text,
                    maxLines = if (subtitle == null) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        
                        style = MaterialTheme.typography.labelMedium,
                        color = Kit.colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions()
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.pageBackground),
    ) {
        row()
        KitHairline()
    }
}

@Composable
internal fun KitIconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Kit.colors.text,
) {
    Box(
        modifier
            .size(48.dp)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else Kit.colors.muted,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
internal fun KitTextAction(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    compact: Boolean = false,
    tint: Color? = null,
    modifier: Modifier = Modifier,
) {
    val c = Kit.colors
    val shape = RoundedCornerShape(Kit.sizes.selector)
    val fill = if (enabled) c.soft else c.soft.copy(alpha = 0.35f)
    Box(
        modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .heightIn(min = if (compact) 32.dp else 38.dp)
                .fishPiPanel(
                    shape = shape,
                    containerColor = fill,
                    borderColor = if (enabled) c.outlineStrong else Color.Transparent,
                    borderWidth = if (enabled) Kit.sizes.border else 0.dp,
                )
                .padding(horizontal = if (compact) 11.dp else 15.dp, vertical = if (compact) 6.dp else 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) (tint ?: c.accent) else c.muted,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun KitSectionHeader(title: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        Text(
            title,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontFamily = FontFamily.Default,
                letterSpacing = 0.sp,
            ),
            fontWeight = FontWeight.Bold,
            color = Kit.colors.text,
        )
        if (actionLabel != null && onAction != null) {
            val count = actionLabel.filter { it.isDigit() }
            Row(
                    Modifier
                        .clip(RoundedCornerShape(Kit.sizes.selector))
                        .clickable(role = Role.Button, onClickLabel = actionLabel, onClick = onAction)
                        .minimumInteractiveComponentSize()
                        .padding(start = 8.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (count.isNotEmpty()) Text(count, style = MaterialTheme.typography.labelLarge, color = Kit.colors.muted, fontWeight = FontWeight.SemiBold)
                    Icon(KitIcons.KeyboardArrowRight, null, tint = Kit.colors.accent, modifier = Modifier.size(19.dp))
                }
        }
    }
}

@Composable
internal fun KitActionRow(
    icon: ImageVector?,
    title: String,
    detail: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    showDivider: Boolean = true,
) {
    val tint = if (danger) Kit.colors.danger else Kit.colors.accent
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
        ) {
            if (icon != null) {
                KitIconTile(icon, tint, size = 40.dp, shape = RoundedCornerShape(minOf(Kit.sizes.selector, 12.dp)))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = if (danger) tint else Kit.colors.text)
                if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted, maxLines = 2)
            }
            Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = Kit.colors.muted.copy(alpha = 0.72f), modifier = Modifier.size(18.dp))
        }
        if (showDivider) KitHairline(startIndent = if (icon != null) 52.dp else 0.dp)
    }
}

@Composable
internal fun KitChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Kit.colors
    val fill = when {
        !enabled -> Color.Transparent
        selected -> c.accent.copy(alpha = 0.12f)
        else -> Color.Transparent
    }
    val ink = when {
        !enabled -> c.muted.copy(alpha = 0.6f)
        selected -> c.accent
        else -> c.muted
    }
    val stroke = when {
        !enabled -> c.outline.copy(alpha = 0.30f)
        selected -> c.accent
        else -> c.outline
    }
    Box(
        modifier
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .heightIn(min = 30.dp)
                .fishPiPanel(
                    shape = RoundedCornerShape(Kit.sizes.selector),
                    containerColor = fill,
                    borderColor = stroke,
                    borderWidth = Kit.sizes.border,
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun KitSwitchRow(
    icon: ImageVector?,
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    showDivider: Boolean = true,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
        ) {
            if (icon != null) {
                KitIconTile(icon, Kit.colors.accent, size = 40.dp, shape = RoundedCornerShape(minOf(Kit.sizes.selector, 12.dp)))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Kit.colors.text)
                if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                modifier = Modifier.clearAndSetSemantics {},
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Kit.colors.primaryText,
                    checkedTrackColor = Kit.colors.accent,
                    checkedBorderColor = Kit.colors.accent,
                    uncheckedThumbColor = Kit.colors.muted,
                    uncheckedTrackColor = Kit.colors.soft,
                    uncheckedBorderColor = Kit.colors.outline.copy(alpha = Kit.sizes.borderOpacity),
                ),
            )
        }
        if (showDivider) KitHairline(startIndent = if (icon != null) 52.dp else 0.dp)
    }
}

@Composable
internal fun KitSelectRow(
    icon: ImageVector?,
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showDivider: Boolean = true,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
        ) {
            if (icon != null) {
                KitIconTile(icon, Kit.colors.accent, size = 40.dp, shape = RoundedCornerShape(minOf(Kit.sizes.selector, 12.dp)))
            }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Kit.colors.text)
            Text(value, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted, maxLines = 1)
            Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = Kit.colors.muted, modifier = Modifier.size(18.dp))
        }
        if (showDivider) KitHairline(startIndent = if (icon != null) 52.dp else 0.dp)
    }
}

@Composable
internal fun KitTabRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Kit.colors
    Row(modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        options.forEachIndexed { index, label ->
            val active = index == selected
            Column(
                Modifier
                    .weight(1f)
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) })
                    .minimumInteractiveComponentSize()
                    .padding(top = 8.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) c.text else c.muted,
                    maxLines = 1,
                )
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .width(if (active) 16.dp else 0.dp)
                        .height(2.dp)
                        .background(if (active) c.accent else Color.Transparent),
                )
            }
        }
    }
}

@Composable
internal fun KitFieldRow(label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, fontWeight = FontWeight.Medium)
        content()
    }
}

@Composable
internal fun KitListSection(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    KitPanel(modifier) {
        KitSectionHeader(title, actionLabel = actionLabel, onAction = onAction)
        content()
    }
}

@Composable
internal fun KitPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    KitCard(modifier = modifier, content = content)
}

@Composable
internal fun KitEmpty(title: String, detail: String? = null, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = KitSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(KitSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(KitIcons.Inbox, null, tint = Kit.colors.muted.copy(alpha = 0.5f), modifier = Modifier.size(26.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Default),
            fontWeight = FontWeight.SemiBold,
            color = Kit.colors.text,
            textAlign = TextAlign.Center,
        )
        if (!detail.isNullOrBlank()) {
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = Kit.colors.muted,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = KitSpacing.lg),
            )
        }
        if (actionLabel != null && onAction != null) KitButton(actionLabel, onAction, prominent = false)
    }
}

@Composable
internal fun KitButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, prominent: Boolean = true) {
    val c = Kit.colors
    val shape = RoundedCornerShape(Kit.sizes.selector)
    val fill = when {
        !enabled -> c.soft.copy(alpha = 0.5f)
        prominent -> c.accent
        else -> c.surface
    }
    val stroke = when {
        !enabled -> c.outline.copy(alpha = 0.30f)
        prominent -> lerp(c.accent, Color.Black, 0.20f)
        else -> c.outlineStrong
    }
    Box(
        modifier
            .heightIn(min = 48.dp)
            .fishPiPanel(
                shape = shape,
                containerColor = fill,
                borderColor = stroke,
                borderWidth = Kit.sizes.border,
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = KitSpacing.xl, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = when {
                !enabled -> c.muted
                prominent -> c.primaryText
                else -> c.accent
            },
        )
    }
}

@Composable
internal fun KitTab(selected: Boolean, action: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: @Composable () -> Unit, label: String) {
    val pressSource = remember { MutableInteractionSource() }
    val pressed by pressSource.collectIsPressedAsState()
    val reducedMotion = rememberReducedMotion()
    val pressScale by animateFloatAsState(if (pressed && !reducedMotion) 0.86f else 1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "tab-press")
    val pressGlow by animateFloatAsState(if (pressed) 1f else 0f, tween(durationMillis = 110), label = "tab-glow")
    val interaction = if (action) Modifier.clickable(interactionSource = pressSource, indication = null, role = Role.Button, onClick = onClick) else
        Modifier.selectable(selected = selected, interactionSource = pressSource, indication = null, role = Role.Tab, onClick = onClick)
    val ink = if (selected) Kit.colors.accent else Kit.colors.muted
    val shape = RoundedCornerShape(minOf(Kit.sizes.selector, 16.dp))
    Box(
        modifier.then(interaction).heightIn(min = 62.dp).padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier
                    .height(32.dp)
                    .widthIn(min = 52.dp)
                    .fishPiPanel(
                        shape = shape,
                        containerColor = if (selected) {
                            Kit.colors.accent.copy(alpha = 0.16f)
                        } else {
                            Kit.colors.accent.copy(alpha = 0.10f * pressGlow)
                        },
                        borderColor = if (selected) {
                            Kit.colors.accent.copy(alpha = 0.55f)
                        } else {
                            Kit.colors.accent.copy(alpha = 0.40f * pressGlow)
                        },
                        borderWidth = if (selected || pressGlow > 0.02f) Kit.sizes.border else 0.dp,
                    ),
                contentAlignment = Alignment.Center,
            ) { CompositionLocalProvider(LocalContentColor provides ink) { icon() } }
            Text(
                label,
                Modifier.padding(top = 1.dp),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.1.sp),
                color = ink,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun KitBackground(modifier: Modifier = Modifier, decorated: Boolean = true, content: @Composable () -> Unit) {
    val c = Kit.colors
    Surface(modifier = modifier, color = Color.Transparent, contentColor = c.onBg) {
        Box(
            Modifier
                .fillMaxSize()
                .background(c.bg)
                .then(
                    if (decorated) {
                        Modifier.background(Brush.verticalGradient(listOf(c.bg, lerp(c.bg, c.surface, 0.6f))))
                    } else {
                        Modifier
                    },
                ),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) { content() }
        }
    }
}
    


