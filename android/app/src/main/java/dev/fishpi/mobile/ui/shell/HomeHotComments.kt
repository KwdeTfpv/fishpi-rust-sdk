package dev.fishpi.mobile.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.feature.home.HomeAction
import dev.fishpi.mobile.feature.home.HotComments
import dev.fishpi.mobile.feature.home.model.HomeHotCommentUiModel
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSpacing

@Composable
internal fun HomeHotComments(
    state: HotComments,
    layout: HomeLayout,
    dispatch: (HomeAction) -> Unit,
    openComment: (String, String) -> Unit,
    openArticle: (String) -> Unit,
    openAll: () -> Unit,
) {
    LaunchedEffect(Unit) { dispatch(HomeAction.ShowHotComments) }
    val c = Kit.colors
    val terminal = layout == HomeLayout.B
    val inset = if (terminal) Modifier.padding(horizontal = Kit.sizes.page) else Modifier
    val row = state.preview
    val next = { dispatch(HomeAction.NextHotComment) }
    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(inset.fillMaxWidth()) {
            val compact = maxWidth < 248.dp * LocalDensity.current.fontScale
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = KitSpacing.touch)
                        .clickable(role = Role.Button, onClickLabel = "查看全部热评", onClick = openAll)
                        .semantics { heading() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (terminal) {
                        Text("01", Modifier.padding(end = KitSpacing.sm), style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = c.accent)
                    }
                    Text("社区热评", Modifier.weight(1f, fill = false),
                        style = if (layout == HomeLayout.A) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold, color = c.text)
                    Icon(KitIcons.KeyboardArrowRight, null, Modifier.size(KitSpacing.lg + KitSpacing.xs), tint = c.muted)
                }
                if (row != null) {
                    val label = when {
                        state.loading -> "加载中"
                        state.error != null && state.nextPreview == null -> "重试"
                        state.canAdvance -> "换一条"
                        else -> "刷新"
                    }
                    HotCommentAction(label, next, enabled = !state.loading, iconOnly = compact)
                }
            }
        }
        if (terminal) Box(Modifier.fillMaxWidth().height(2.dp).background(c.text))
        Column(inset.fillMaxWidth().padding(top = KitSpacing.sm)) {
            if (row != null) {
                Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    HotExcerpt(row, true, openComment, openArticle)
                }
            } else if (state.loading || (state.nextPage == 1 && state.error == null)) {
                KitSkeletonList(rows = 1)
            }
            val message = when {
                state.loading -> null
                state.error != null && (row == null || state.nextPreview == null) -> state.error
                row == null && state.hasMore && state.nextPage > 1 -> "这几篇帖子暂无热评"
                row == null && !state.hasMore -> "暂时没有热评"
                state.skippedEmptyPages && state.nextPreview == null -> "暂未找到新热评，可继续查看下一条"
                row != null && !state.canAdvance -> "已看完本轮热评"
                else -> null
            }
            if (message != null) {
                Row(Modifier.fillMaxWidth().padding(top = KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    Text(message, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium, color = if (state.error == null) c.muted else c.danger)
                    if (row == null) {
                        HotCommentAction(when {
                            state.error != null -> "重试"
                            state.hasMore -> "继续找"
                            else -> "刷新"
                        }, next)
                    }
                }
            }
        }
    }
}

@Composable
private fun HotCommentAction(label: String, onClick: () -> Unit, enabled: Boolean = true, iconOnly: Boolean = false) {
    val tint = if (enabled) Kit.colors.link else Kit.colors.muted
    Row(
        Modifier.sizeIn(minWidth = KitSpacing.touch, minHeight = KitSpacing.touch)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(start = if (iconOnly) KitSpacing.xs else KitSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs, Alignment.CenterHorizontally),
    ) {
        Icon(if (enabled) KitIcons.Refresh else KitIcons.Clock, if (iconOnly) label else null,
            Modifier.size(if (iconOnly) KitSpacing.xl else KitSpacing.lg), tint = tint)
        if (!iconOnly) Text(label, style = MaterialTheme.typography.labelLarge, color = tint)
    }
}

@Composable
internal fun HotExcerpt(
    row: HomeHotCommentUiModel,
    preview: Boolean,
    openComment: (String, String) -> Unit,
    openArticle: (String) -> Unit,
) {
    val c = Kit.colors
    val name = row.nickname.ifBlank { row.author }.ifBlank { "社区成员" }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stackMeta = maxWidth < 248.dp * LocalDensity.current.fontScale
        Column(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = "查看原评论") { openComment(row.articleId, row.commentId) }
                    .padding(top = if (preview) 0.dp else KitSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    HomeAvatar(name, row.avatar, if (preview) KitSpacing.lg * 2 else KitSpacing.xl, Modifier.clearAndSetSemantics {})
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = c.text,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!stackMeta) HotMetadata(row)
                }
                if (stackMeta) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        HotMetadata(row)
                    }
                }
                Text(row.content, style = MaterialTheme.typography.bodyLarge,
                    color = c.onBg, fontWeight = if (preview) FontWeight.Medium else FontWeight.Normal,
                    maxLines = if (preview) 3 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = KitSpacing.touch)
                    .clickable(role = Role.Button, onClickLabel = "阅读原帖") { openArticle(row.articleId) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs),
            ) {
                Text(row.articleTitle.ifBlank { "阅读原帖" }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                    color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(KitIcons.KeyboardArrowRight, null, Modifier.size(KitSpacing.lg), tint = c.muted)
            }
        }
    }
}

@Composable
private fun HotMetadata(row: HomeHotCommentUiModel) {
    val c = Kit.colors
    Text(row.time, style = MaterialTheme.typography.labelMedium, color = c.muted, maxLines = 1)
    if (row.upCount > 0) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            Icon(KitIcons.ThumbUp, null, Modifier.size(KitSpacing.lg), tint = c.accent)
            Text("${row.upCount} 赞", style = MaterialTheme.typography.labelLarge, color = c.text, fontWeight = FontWeight.SemiBold)
        }
    }
}
