package dev.fishpi.mobile.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.feature.home.HomeAction
import dev.fishpi.mobile.feature.home.HotComments
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitListPaging
import dev.fishpi.mobile.ui.kit.KitPageColumn
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitTopBar

@Composable
internal fun HotCommentsPage(
    state: HotComments,
    dispatch: (HomeAction) -> Unit,
    onBack: () -> Unit,
    openComment: (String, String) -> Unit,
    openArticle: (String) -> Unit,
) {
    LaunchedEffect(Unit) { dispatch(HomeAction.ShowHotComments) }
    val refresh = { dispatch(HomeAction.RefreshHotComments) }
    val more = { dispatch(HomeAction.LoadMoreHotComments) }
    val retry = if (state.retryRefresh) refresh else more
    KitPageColumn(horizontalAlignment = Alignment.CenterHorizontally) {
        KitTopBar("全部热评", onBack) {
            KitIconAction(KitIcons.Refresh, "刷新热评", refresh, enabled = !state.loading)
        }
        if (state.rows.isNotEmpty() && state.retryRefresh) {
            if (state.loading) HotListStatus("正在刷新热评…")
            else if (state.error != null) HotListStatus(state.error, true, "重试", refresh)
        }
        val list = key(state.revision) { rememberLazyListState() }
        KitListPaging(
            list, enabled = state.rows.isNotEmpty() && state.hasMore && !state.loading &&
                state.error == null && !state.skippedEmptyPages && !state.partial,
            revision = state.nextPage, onLoadMore = more,
        )
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth(),
            contentPadding = PaddingValues(start = Kit.sizes.page, end = Kit.sizes.page, bottom = Kit.sizes.section),
        ) {
            if (state.rows.isEmpty()) {
                item("empty") {
                    when {
                        state.loading || (state.nextPage == 1 && state.error == null) -> KitSkeletonList(rows = 4)
                        state.error != null -> KitEmpty("无法加载热评", state.error, "重试", retry)
                        state.hasMore -> KitEmpty("这几篇帖子暂无热评", actionLabel = "继续找", onAction = more)
                        else -> KitEmpty("暂时没有热评", actionLabel = "刷新", onAction = refresh)
                    }
                }
            } else {
                items(state.rows, key = { "comment:${it.commentId}" }) { row ->
                    Column {
                        HotExcerpt(row, false, openComment, openArticle)
                        KitHairline()
                    }
                }
                if (!state.retryRefresh) item("footer") {
                    when {
                        state.loading -> HotListStatus("正在加载更多热评…")
                        state.error != null -> HotListStatus(state.error, true, "重试", retry)
                        state.partial -> HotListStatus("部分帖子的评论未能加载", action = if (state.hasMore) "加载更多" else "刷新",
                            onClick = if (state.hasMore) more else refresh)
                        state.skippedEmptyPages -> HotListStatus("暂未找到新热评", action = "继续找", onClick = more)
                        state.hasMore -> HotListStatus(action = "加载更多", onClick = more)
                        else -> HotListStatus("已看完全部热评")
                    }
                }
            }
        }
    }
}

@Composable
private fun HotListStatus(text: String? = null, error: Boolean = false, action: String? = null, onClick: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = KitSpacing.md), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        if (text != null) Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, color = if (error) Kit.colors.danger else Kit.colors.muted)
        if (action != null && onClick != null) KitTextAction(action, onClick, compact = true)
    }
}
