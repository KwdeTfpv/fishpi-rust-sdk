package dev.fishpi.mobile.shared.message.native

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import dev.fishpi.mobile.FishPiPalette
import dev.fishpi.mobile.FishPiThemeTokens
import kotlin.math.roundToInt

internal data class NativeMessageTheme(
    val background: Int = Color.rgb(246, 241, 232),
    val wallpaperColors: List<Int> = listOf(Color.rgb(246, 241, 232)),
    val wallpaperImageUri: String? = null,
    val incomingBubble: Int = Color.WHITE,
    val outgoingBubble: Int = Color.rgb(255, 231, 198),
    val bubbleBorder: Int = Color.argb(44, 132, 120, 106),
    val bubbleText: Int = Color.rgb(36, 32, 28),
    val weakText: Int = Color.rgb(132, 120, 106),
    val authorName: Int = Color.rgb(237, 143, 38),
    val clientText: Int = Color.rgb(132, 120, 106),
    val clientBackground: Int = Color.argb(32, 237, 143, 38),
    val timeText: Int = Color.rgb(132, 120, 106),
    val accent: Int = Color.rgb(237, 143, 38),
    val linkText: Int = Color.rgb(237, 143, 38),
    val quoteText: Int = Color.rgb(132, 120, 106),
    val quoteLine: Int = Color.rgb(132, 120, 106),
    val serviceBackground: Int = Color.argb(130, 237, 143, 38),
    val quoteBackground: Int = Color.rgb(250, 244, 236),
    val bodyTextSizeSp: Float = 15f,
    val authorNameTextSizeSp: Float = 11f,
    val metaTimeTextSizeSp: Float = 12f,
    val labelTextSizeSp: Float = 12f,
    val microTextSizeSp: Float = 11f,
    val reactionTextSizeSp: Float = 13f,
    val videoPlaceholderTextSizeSp: Float = 15f,
    val mediaPlaceholderTextSizeSp: Float = 16f,
    val cardTitleTextSizeSp: Float = 14f,
    val cardHeadingTextSizeSp: Float = 15f,
    val cardBodyTextSizeSp: Float = 13f,
    val cardGlyphTextSizeSp: Float = 22f,
    val serviceTextSizeSp: Float = 11f,
    val radiusSelectorDp: Float = 999f,
    val radiusFieldDp: Float = 18f,
    val radiusBoxDp: Float = 12f,
    val spacingItemDp: Float = 8f,
    val spacingControlDp: Float = 10f,
    val spacingMicroDp: Float = 4f,
    val spacingTightDp: Float = 2f,
    val borderWidthDp: Float = 1f,
    val depth: Float = 0.1f,
    val avatarSizeDp: Float = 38f,
    val stackedAvatarSizeDp: Float = 20f,
    val avatarFallbackTextSizeSp: Float = 15f,
    val bubbleTopMarginDp: Float = 2f,
    val bubblePaddingHorizontalExtraDp: Float = 1f,
    val bubblePaddingTopExtraDp: Float = -2f,
    val bubblePaddingBottomExtraDp: Float = -1f,
    val bubbleMinWidthDp: Float = 42f,
    val contentWidthFraction: Float = 0.68f,
    val mediaWidthFraction: Float = 0.60f,
    val authorLineTopMarginDp: Float = 5f,
    val metaTopMarginDp: Float = 3f,
    val linkCardFill: Int = quoteBackground,
    val linkCardBorder: Int = bubbleBorder,
) {
    companion object {
        fun forChat(palette: FishPiPalette, tokens: FishPiThemeTokens): NativeMessageTheme =
            fromTheme(palette, tokens).copy(
                bodyTextSizeSp = 14f,
                authorNameTextSizeSp = 12f,
                metaTimeTextSizeSp = 12f,
                bubblePaddingHorizontalExtraDp = 4f,
                bubblePaddingTopExtraDp = 0f,
                bubblePaddingBottomExtraDp = 0f,
                bubbleMinWidthDp = 0f,
                metaTopMarginDp = 2f,
            )

        fun fromTheme(palette: FishPiPalette, tokens: FishPiThemeTokens): NativeMessageTheme {
            val isDark = palette.chatBackground.luminance() < 0.5f
            val bubbleBase = if (isDark) palette.chatBackground else palette.surface
            val incomingBubble = if (isDark) {
                palette.incomingBubble.copy(alpha = 0.88f).compositeOver(bubbleBase)
            } else {
                palette.incomingBubble.copy(alpha = 0.98f).compositeOver(bubbleBase)
            }
            val outgoingBubble = palette.outgoingBubble
            val quoteBackground = if (isDark) {
                palette.quoteBackground.copy(alpha = 0.78f).compositeOver(bubbleBase)
            } else {
                palette.quoteBackground.copy(alpha = 0.72f).compositeOver(palette.surface)
            }
            val bubbleBorder = palette.outline
            return NativeMessageTheme(
                background = palette.chatBackground.toArgb(),
                wallpaperColors = palette.wallpaperColors.map { it.toArgb() }.ifEmpty { listOf(palette.chatBackground.toArgb()) },
                wallpaperImageUri = palette.wallpaperImageUri,
                incomingBubble = incomingBubble.toArgb(),
                outgoingBubble = outgoingBubble.toArgb(),
                bubbleBorder = bubbleBorder.toArgb(),
                bubbleText = palette.onSurface.toArgb(),
                weakText = palette.weakText.toArgb(),
                authorName = palette.userName.toArgb(),
                clientText = palette.clientText.toArgb(),
                clientBackground = palette.clientBackground.copy(alpha = 0.72f).toArgb(),
                timeText = palette.timeText.toArgb(),
                accent = palette.accent.toArgb(),
                linkText = palette.linkText.toArgb(),
                quoteText = palette.quoteText.toArgb(),
                quoteLine = palette.quoteLine.toArgb(),
                serviceBackground = palette.accent.copy(alpha = 0.26f).toArgb(),
                quoteBackground = quoteBackground.toArgb(),
                radiusSelectorDp = tokens.radius.selector,
                radiusFieldDp = tokens.radius.field,
                radiusBoxDp = tokens.radius.box,
                spacingItemDp = tokens.spacing.item,
                spacingControlDp = tokens.spacing.control,
                borderWidthDp = tokens.border.width,
                depth = tokens.depth.level,
            )
        }
    }
}

internal fun NativeMessageTheme.wallpaperDrawable(): GradientDrawable =
    GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        wallpaperColors.ifEmpty { listOf(background) }.toIntArray(),
    )

internal fun contentWidthPx(view: View, fraction: Float): Int {
    val config = view.resources.configuration
    val fontScale = config.fontScale.takeIf { it > 0f } ?: 1f
    val widthDp = config.screenWidthDp / fontScale * fraction
    return (widthDp * view.resources.displayMetrics.density).roundToInt()
}

