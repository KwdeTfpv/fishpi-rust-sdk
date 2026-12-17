package dev.fishpi.mobile.ui.feed

import dev.fishpi.mobile.ui.kit.KitPageColumn

import dev.fishpi.mobile.ui.bottomBarContentPadding
import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.compat.feed.FeedImage
import dev.fishpi.mobile.compat.feed.FeedRichContent
import dev.fishpi.mobile.domain.feed.FeedAction
import dev.fishpi.mobile.domain.feed.FeedController
import dev.fishpi.mobile.domain.feed.FeedEntry
import dev.fishpi.mobile.domain.feed.FeedTimeline
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.shell.ASectionHeader
import dev.fishpi.mobile.ui.shell.BSectionHeader
import dev.fishpi.mobile.ui.shell.HomeLayout
import dev.fishpi.mobile.ui.shell.LocalHomeLayout

@Composable
internal fun FeedHomeSection(
    controller: FeedController,
    onOpenTimeline: () -> Unit,
    onOpenUser: (String) -> Unit,
) {
    val state by controller.timeline.collectAsStateWithLifecycle()
    val layout = LocalHomeLayout.current
    if (layout == HomeLayout.B) {
        val c = Kit.colors
        Column(Modifier.fillMaxWidth()) {
            BSectionHeader("01", "清风明月", "全部动态", onOpenTimeline)
            when {
                state.entries.isEmpty() -> Box(Modifier.padding(horizontal = Kit.sizes.page)) {
                    FeedEmpty(state) { controller.dispatch(FeedAction.Refresh) }
                }
                else -> {
                    state.refreshError?.let { message ->
                        Box(Modifier.padding(horizontal = Kit.sizes.page)) {
                            FeedRetry(message, "重试刷新") { controller.dispatch(FeedAction.Refresh) }
                        }
                    }
                    state.entries.take(2).forEachIndexed { index, entry ->
                        if (index > 0) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(c.outlineStrong.copy(alpha = 0.35f)))
                        }
                        Box(Modifier.padding(horizontal = Kit.sizes.page)) {
                            FeedCard(entry, onOpenUser)
                        }
                    }
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            if (layout == HomeLayout.A) {
                ASectionHeader("清风明月", "全部动态", onOpenTimeline)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "清风明月",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    KitIconAction(KitIcons.KeyboardArrowRight, "查看全部动态", onOpenTimeline)
                }
            }
            when {
                state.entries.isEmpty() -> FeedEmpty(state) { controller.dispatch(FeedAction.Refresh) }
                else -> {
                    state.refreshError?.let { message ->
                        FeedRetry(message, "重试刷新") { controller.dispatch(FeedAction.Refresh) }
                    }
                    state.entries.take(2).forEach { entry -> FeedCard(entry, onOpenUser) }
                }
            }
        }
    }
}

@Composable
internal fun FeedTimelineRoute(
    controller: FeedController,
    onBack: () -> Unit,
    onCompose: () -> Unit,
    onOpenUser: (String) -> Unit,
) {
    val state by controller.timeline.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    LaunchedEffect(list, controller, state.nextPage, state.hasMore, state.refreshing, state.loadingOlder, state.olderError) {
        if (!state.hasMore || state.refreshing || state.loadingOlder || state.olderError != null || state.entries.isEmpty()) {
            return@LaunchedEffect
        }
        snapshotFlow { list.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1 }.collect { furthest ->
            if (furthest >= (state.entries.lastIndex - 2).coerceAtLeast(0)) controller.dispatch(FeedAction.Older)
        }
    }
    KitPageColumn(background = androidx.compose.ui.graphics.Color.Transparent) {
        KitTopBar(title = "清风明月", onBack = onBack, actions = {
            KitIconAction(KitIcons.Refresh, "刷新清风明月", onClick = { controller.dispatch(FeedAction.Refresh) })
            KitIconAction(KitIcons.Edit, "发布清风明月", onClick = onCompose)
        })
        if (state.entries.isEmpty()) {
            Column(Modifier.weight(1f).padding(Kit.sizes.page)) {
                FeedEmpty(state) { controller.dispatch(FeedAction.Refresh) }
            }
        } else {
            state.refreshError?.let { message ->
                FeedRetry(message, "重试刷新") { controller.dispatch(FeedAction.Refresh) }
            }
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(
            start = Kit.sizes.page,
            end = Kit.sizes.page,
            top = Kit.sizes.page,
            bottom = Kit.sizes.page + bottomBarContentPadding(),
        ),
                verticalArrangement = Arrangement.spacedBy(KitSpacing.md),
            ) {
                items(state.entries, key = { it.key }) { entry -> FeedCard(entry, onOpenUser) }
                item(key = "paging") {
                    val error = state.olderError
                    when {
                        state.loadingOlder -> Text("正在加载更早动态…", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                        error != null -> FeedRetry(error, "重试加载更早动态") { controller.dispatch(FeedAction.Older) }
                        !state.hasMore -> Text("没有更早的动态", style = MaterialTheme.typography.bodySmall)
                        else -> KitTextAction("加载更早动态", { controller.dispatch(FeedAction.Older) }, enabled = !state.refreshing, compact = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedCard(entry: FeedEntry, onOpenUser: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = KitSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        FeedCardContent(entry, onOpenUser)
    }
}

@Composable
private fun FeedCardContent(entry: FeedEntry, onOpenUser: (String) -> Unit) {
    val author = entry.nickname.ifBlank { entry.author }.ifBlank { "鱼友" }
    val layout = LocalHomeLayout.current
    val avatarShape = if (layout == HomeLayout.B) RoundedCornerShape(Kit.sizes.selector) else CircleShape
    Row(
        modifier = Modifier.fillMaxWidth().then(
            if (entry.author.isBlank()) Modifier else Modifier.clickable(
                onClickLabel = "查看${author}的资料",
                role = Role.Button,
            ) { onOpenUser(entry.author) },
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        FeedImage(
            dev.fishpi.mobile.compat.content.safeWebSource(entry.avatar),
            "${author}的头像",
            Modifier.size(40.dp).clip(avatarShape),
        )
        Column(Modifier.weight(1f)) {
            Text(
                author,
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                entry.timestamp,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = if (layout == HomeLayout.B) FontFamily.Monospace else null,
                color = Kit.colors.muted,
            )
        }
    }
    FeedRichContent(entry.html, onOpenUser)
}

@Composable
private fun FeedEmpty(state: FeedTimeline, onRefresh: () -> Unit) {
    when {
        state.refreshError != null -> KitEmpty("动态加载失败", state.refreshError, "重试", onRefresh)
        state.refreshing || state.nextPage <= 1 -> Unit
        else -> KitEmpty("暂无动态", "新的清风明月会显示在这里", "刷新", onRefresh)
    }
}

@Composable
private fun FeedRetry(message: String, label: String, action: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = KitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
        KitTextAction(label, action, compact = true)
    }
}

