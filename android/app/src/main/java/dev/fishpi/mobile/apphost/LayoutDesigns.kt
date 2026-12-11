package dev.fishpi.mobile.apphost

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import dev.fishpi.mobile.FishPiBorderTokens
import dev.fishpi.mobile.FishPiColorTokens
import dev.fishpi.mobile.FishPiDepthTokens
import dev.fishpi.mobile.FishPiPalette
import dev.fishpi.mobile.FishPiRadiusTokens
import dev.fishpi.mobile.FishPiSpacingTokens
import dev.fishpi.mobile.FishPiThemeColorScheme
import dev.fishpi.mobile.FishPiThemeTokens
import dev.fishpi.mobile.ui.shell.HomeLayout

internal const val LayoutDesignKey = "layout-design"

internal data class LayoutDesign(val tokens: FishPiThemeTokens, val palette: FishPiPalette)

private data class Shades(
    val background: Long,
    val surface: Long,
    val soft: Long,
    val text: Long,
    val muted: Long,
    val accent: Long,
    val line: Long,
    val incoming: Long,
    val outgoing: Long,
    val onAccent: Long,
    val link: Long,
)

private data class Semantics(val success: Long, val warning: Long, val error: Long)

private val LightSemantics = Semantics(success = 0xFF1E7B4F, warning = 0xFF8F5E00, error = 0xFFB3261E)
private val DarkSemantics = Semantics(success = 0xFF4ADE80, warning = 0xFFF0C060, error = 0xFFFF8A8A)
private val BrightSemantics = Semantics(success = 0xFF2DD463, warning = 0xFFE0B32A, error = 0xFFF87171)

internal fun layoutDesign(layout: HomeLayout, dark: Boolean): LayoutDesign {
    val sem = when {
        layout == HomeLayout.B && dark -> BrightSemantics
        dark -> DarkSemantics
        else -> LightSemantics
    }
    val shades = when (layout) {
        HomeLayout.A -> if (dark) Shades(0xFF0D100E, 0xFF151917, 0xFF1E2320, 0xFFECEFEC, 0xFF9AA39D, 0xFF8FD8B4, 0xFF6E6E6E, 0xFF151917, 0xFF30433A, 0xFF0B1512, 0xFF7FC8A6)
        else Shades(0xFFF6F6F2, 0xFFFFFFFF, 0xFFE8ECE8, 0xFF17201B, 0xFF5A6660, 0xFF245C46, 0xFF8E968F, 0xFFFFFFFF, 0xFFD8E2DE, 0xFFFFFFFF, 0xFF2F7A57)
        HomeLayout.B -> if (dark) Shades(0xFF0E1214, 0xFF161C20, 0xFF1E262C, 0xFFE8EEF1, 0xFF93A0A8, 0xFF5B8DEF, 0xFF5F6A72, 0xFF161C20, 0xFF25354E, 0xFF071018, 0xFF7FB8D8)
        else Shades(0xFFE4E0D8, 0xFFFCFAF4, 0xFFD8D3C8, 0xFF12100E, 0xFF4A453D, 0xFF123C8C, 0xFF6F6A61, 0xFFFCFAF4, 0xFFD2D8E1, 0xFFFFFFFF, 0xFF2C6BD6)
        HomeLayout.C -> if (dark) Shades(0xFF0B0F14, 0xFF131A21, 0xFF1B242D, 0xFFE6ECF2, 0xFF93A1AE, 0xFF7FB6D0, 0xFF5E6A75, 0xFF131A21, 0xFF2B3C48, 0xFF08131A, 0xFF9FD3EA)
        else Shades(0xFFEFF2F8, 0xFFFFFFFF, 0xFFE4EAF5, 0xFF131C26, 0xFF52606E, 0xFF2F5F78, 0xFF869097, 0xFFFFFFFF, 0xFFDAE2E7, 0xFFFFFFFF, 0xFF2E6E8C)
    }
    return LayoutDesign(tokens = shades.tokens(dark, layout, sem), palette = shades.palette(sem))
}

private fun Shades.tokens(dark: Boolean, layout: HomeLayout, sem: Semantics) = FishPiThemeTokens(
    colorScheme = if (dark) FishPiThemeColorScheme.Dark else FishPiThemeColorScheme.Light,
    colors = FishPiColorTokens(
        base100 = Color(background),
        base200 = Color(surface),
        base300 = Color(soft),
        baseContent = Color(text),
        primary = Color(accent),
        primaryContent = Color(onAccent),
        secondary = Color(link),
        secondaryContent = Color(onAccent),
        accent = Color(accent),
        accentContent = Color(onAccent),
        neutral = Color(line),
        neutralContent = Color(muted),
        info = Color(link),
        success = Color(sem.success),
        warning = Color(sem.warning),
        error = Color(sem.error),
        messageOutgoing = Color(outgoing),
    ),
    radius = if (layout == HomeLayout.B) FishPiRadiusTokens(selector = 0f, field = 0f, box = 0f, shell = 0f, control = 0f, tile = 0f, card = 0f, hero = 0f)
    else FishPiRadiusTokens(selector = 999f, field = 14f, box = 20f, shell = 26f),
    spacing = if (layout == HomeLayout.B) FishPiSpacingTokens(page = 12f, section = 12f, item = 8f, control = 8f)
    else FishPiSpacingTokens(page = 14f, section = 14f, item = 8f, control = 10f),
    border = FishPiBorderTokens(width = 1f, opacity = 1f),
    depth = FishPiDepthTokens(level = 0f),
)

private fun Shades.palette(sem: Semantics) = FishPiPalette(
    background = Color(background),
    chatBackground = Color(background),
    wallpaperColors = listOf(Color(background), Color(soft), Color(surface)),
    surface = Color(surface),
    surfaceElevated = Color(surface),
    surfaceContainer = Color(soft),
    onSurface = Color(text),
    weakText = Color(muted),
    userName = Color(accent),
    clientText = Color(muted),
    clientBackground = Color(soft),
    timeText = Color(muted),
    outline = lerp(Color(line), Color(surface), 0.62f),
    outlineStrong = Color(line),
    accent = Color(accent),
    quoteBackground = Color(soft).copy(alpha = 0.72f),
    outgoingBubble = Color(outgoing),
    incomingBubble = Color(incoming),
    linkText = Color(link),
    quoteText = Color(muted),
    quoteLine = Color(accent),
    toolDefault = Color(accent),
    toolGallery = Color(sem.success),
    toolCamera = Color(link),
    toolRedPacket = Color(sem.error),
)


