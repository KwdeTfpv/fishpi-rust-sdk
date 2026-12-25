package dev.fishpi.mobile.ui.feedback

import dev.fishpi.mobile.ui.kit.KitSurface

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import coil3.compose.SubcomposeAsyncImage
import dev.fishpi.mobile.FishPiNotice
import dev.fishpi.mobile.FishPiNoticeType
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTheme

@Composable
internal fun FeedbackHost() {
    val notices by FishPiNotifier.notices.collectAsState()
    if (notices.isEmpty()) return
    KitTheme {
        Box(Modifier.fillMaxSize().zIndex(Float.MAX_VALUE).safeDrawingPadding().imePadding().padding(horizontal = Kit.sizes.page), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.padding(top = KitSpacing.sm), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                notices.forEach { notice -> key(notice.id) {
                    var shown by remember { mutableStateOf(false) }
                    LaunchedEffect(notice.id) { shown = true }
                    AnimatedVisibility(shown, enter = fadeIn() + slideInVertically(initialOffsetY = { -it / 3 })) { FeedbackCard(notice) }
                } }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedbackCard(notice: FishPiNotice) {
    val colors = Kit.colors
    val clipboard = LocalClipboardManager.current
    val close = { FishPiNotifier.dismiss(notice.id) }
    val copy = { clipboard.setText(AnnotatedString(notice.message)); close(); FishPiNotifier.success("已复制通知内容") }
    val label = when (notice.type) { FishPiNoticeType.Success -> "成功"; FishPiNoticeType.Error -> "错误"; FishPiNoticeType.Warning -> "提醒"; FishPiNoticeType.Info -> "消息" }
    KitSurface(modifier = Modifier.widthIn(max = KitSpacing.touch * 8).clip(MaterialTheme.shapes.medium)
        .combinedClickable(
            onClickLabel = if (notice.onLocate != null) "定位聊天室消息" else "关闭通知",
            onClick = { close(); notice.onLocate?.invoke() },
            onLongClickLabel = "复制通知内容", onLongClick = copy,
        )
        .pointerInput(notice.id) {
            val threshold = KitSpacing.touch.toPx(); var dragged = 0f
            detectVerticalDragGestures(onDragStart = { dragged = 0f }, onVerticalDrag = { change, dy -> change.consume(); dragged += dy }, onDragEnd = { if (kotlin.math.abs(dragged) >= threshold) close() })
        }.semantics(mergeDescendants = true) { liveRegion = if (notice.type == FishPiNoticeType.Error) LiveRegionMode.Assertive else LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium, color = colors.text, contentColor = colors.surface,
        border = BorderStroke(Kit.sizes.border, colors.outline), shadowElevation = Kit.sizes.depth) {
        Row(Modifier.heightIn(min = KitSpacing.touch).padding(horizontal = KitSpacing.md, vertical = KitSpacing.sm), horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(KitSpacing.xl), contentAlignment = Alignment.Center) {
                if (notice.avatarUrl.isBlank()) TypeIcon(notice.type, label, colors.surface)
                else SubcomposeAsyncImage(model = notice.avatarUrl, imageLoader = rememberFishPiImageLoader(), contentDescription = label,
                    modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop,
                    error = { TypeIcon(notice.type, label, colors.surface) }, loading = { TypeIcon(notice.type, label, colors.surface) })
            }
            Text(notice.message, modifier = Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, maxLines = 8, overflow = TextOverflow.Ellipsis)
            if (notice.onLocate != null) Text("定位", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun TypeIcon(type: FishPiNoticeType, label: String, color: Color) {
    Icon(when (type) { FishPiNoticeType.Info -> KitIcons.Info; FishPiNoticeType.Success -> KitIcons.CheckCircle; FishPiNoticeType.Warning -> KitIcons.WarningAmber; FishPiNoticeType.Error -> KitIcons.ErrorOutline }, label, Modifier.size(KitSpacing.lg), tint = color)
}
