package dev.fishpi.mobile.ui.feedback

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import dev.fishpi.mobile.shared.message.copyToClipboard
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import dev.fishpi.mobile.FishPiNotice
import dev.fishpi.mobile.FishPiNoticeType
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.shared.content.safeWebSource
import dev.fishpi.mobile.ui.kit.*
import kotlin.math.abs

internal object FeedbackStyle {
    val maxWidth = KitSpacing.touch * 9
    val avatar = KitSpacing.xl + KitSpacing.lg
    val inset = KitSpacing.sm + KitSpacing.xs
    const val enterMs = 180
    const val exitMs = 120
}

internal fun Color.readableOn(background: Color, fallback: Color): Color {
    val bg = background.luminance() + .05f
    fun ratio(color: Color): Float {
        val fg = color.compositeOver(background).luminance() + .05f
        return maxOf(fg, bg) / minOf(fg, bg)
    }
    return when {
        ratio(this) >= 4.5f -> this
        ratio(fallback) >= 4.5f -> fallback
        ratio(Color.White) > ratio(Color.Black) -> Color.White
        else -> Color.Black
    }
}

@Composable
internal fun FeedbackHost() {
    val notices by FishPiNotifier.notices.collectAsState()
    var mounted by remember { mutableStateOf(false) }
    val reduced = rememberReducedMotion()
    LaunchedEffect(notices.isEmpty(), reduced) {
        if (notices.isEmpty() && !reduced) kotlinx.coroutines.delay(FeedbackStyle.exitMs.toLong())
        mounted = notices.isNotEmpty()
    }
    if (!mounted && notices.isEmpty()) return
    KitTheme {
        Box(Modifier.fillMaxSize().zIndex(Float.MAX_VALUE).safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.padding(horizontal = Kit.sizes.page).widthIn(max = FeedbackStyle.maxWidth),
                contentPadding = PaddingValues(vertical = KitSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(KitSpacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                userScrollEnabled = false,
            ) {
                items(notices.asReversed(), key = { it.id }) { notice ->
                    val motion = if (reduced) Modifier else Modifier.animateItem(
                        fadeInSpec = tween(FeedbackStyle.enterMs, easing = LinearOutSlowInEasing),
                        placementSpec = tween(FeedbackStyle.enterMs, easing = LinearOutSlowInEasing),
                        fadeOutSpec = tween(FeedbackStyle.exitMs, easing = FastOutLinearInEasing),
                    )
                    Box(motion.fillMaxWidth(), contentAlignment = Alignment.Center) { FeedbackItem(notice, reduced) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedbackItem(notice: FishPiNotice, reduced: Boolean) {
    val context = LocalContext.current
    val close = { FishPiNotifier.dismiss(notice.id) }
    var drag by remember { mutableFloatStateOf(0f) }
    val offset by animateFloatAsState(if (reduced) 0f else drag, tween(if (drag == 0f) FeedbackStyle.exitMs else 0), label = "notice-drag")
    val banner = notice.onLocate != null
    val motion = Modifier.graphicsLayer { translationY = offset }
    val interaction = Modifier.pointerInput(notice.id) {
            val threshold = KitSpacing.touch.toPx()
            detectVerticalDragGestures(
                onDragStart = { drag = 0f },
                onVerticalDrag = { change, dy -> change.consume(); drag += dy },
                onDragCancel = { drag = 0f },
                onDragEnd = { if (abs(drag) >= threshold) close() else drag = 0f },
            )
        }
        .semantics(mergeDescendants = true) {
            liveRegion = if (notice.type == FishPiNoticeType.Error) LiveRegionMode.Assertive else LiveRegionMode.Polite
            dismiss { close(); true }
        }
        .combinedClickable(
            role = Role.Button,
            onClickLabel = if (banner) "查看消息" else "关闭通知",
            onClick = { close(); notice.onLocate?.invoke() },
            onLongClickLabel = "复制通知内容",
            onLongClick = {
                try {
                    context.copyToClipboard("通知内容", notice.text)
                    close()
                    FishPiNotifier.success("已复制通知内容")
                } catch (_: RuntimeException) {
                    FishPiNotifier.error("无法复制通知内容")
                }
            },
        )
    Box(motion) {
        if (banner) MessageBanner(notice, interaction) else TopHint(notice, interaction)
    }
}

@Composable
private fun TopHint(notice: FishPiNotice, interaction: Modifier) {
    val colors = Kit.colors
    val tone = when (notice.type) {
        FishPiNoticeType.Error -> colors.danger
        FishPiNoticeType.Warning -> colors.warm
        else -> colors.accent
    }
    val subtle = notice.type == FishPiNoticeType.Info || notice.type == FishPiNoticeType.Success
    val background = lerp(colors.text, tone, if (subtle) .10f else .22f).copy(alpha = 1f)
    val ink = colors.surface.readableOn(background, colors.bg)
    Row(
        interaction.sizeIn(minWidth = KitSpacing.touch, minHeight = KitSpacing.touch).wrapContentSize()
            .background(background, RoundedCornerShape(Kit.sizes.selector.coerceAtMost(KitSpacing.sm)))
            .padding(horizontal = FeedbackStyle.inset, vertical = KitSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (notice.type == FishPiNoticeType.Error || notice.type == FishPiNoticeType.Warning) {
            val error = notice.type == FishPiNoticeType.Error
            Icon(if (error) KitIcons.ErrorOutline else KitIcons.WarningAmber, if (error) "错误" else "提醒",
                Modifier.size(KitSpacing.lg + KitSpacing.xs), tint = ink)
        }
        Column(Modifier.weight(1f, fill = false)) {
            notice.title?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = ink) }
            Text(notice.message, style = MaterialTheme.typography.bodyMedium, color = ink,
                fontWeight = FontWeight.Normal, maxLines = 8, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MessageBanner(notice: FishPiNotice, interaction: Modifier) {
    val colors = Kit.colors
    val background = lerp(colors.raised, colors.accent, .08f).copy(alpha = 1f)
    val ink = colors.onRaised.readableOn(background, colors.text)
    val secondary = colors.muted.readableOn(background, ink)
    KitSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Kit.sizes.field),
        color = background, contentColor = ink,
        shadowElevation = Kit.sizes.depth.coerceAtMost(KitElevation.control),
    ) {
        Row(interaction.fillMaxWidth().padding(FeedbackStyle.inset),
            horizontalArrangement = Arrangement.spacedBy(FeedbackStyle.inset), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(FeedbackStyle.avatar).clip(MaterialTheme.shapes.small).background(colors.soft),
                contentAlignment = Alignment.Center) {
                Icon(KitIcons.ChatBubbleOutline, null, Modifier.size(KitSpacing.xl), tint = colors.accent.readableOn(colors.soft, colors.text))
                safeWebSource(notice.avatarUrl)?.let { source ->
                    AsyncImage(model = source, imageLoader = rememberFishPiImageLoader(), contentDescription = null,
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
            Column(Modifier.weight(1f)) {
                notice.title?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(notice.message, color = secondary, style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(KitIcons.KeyboardArrowRight, null, Modifier.size(KitSpacing.lg), tint = secondary)
        }
    }
}
