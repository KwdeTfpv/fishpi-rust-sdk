package dev.fishpi.mobile.ui.kit

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

@Composable
internal fun KitListPaging(listState: LazyListState, enabled: Boolean, revision: Any? = 0, onLoadMore: () -> Unit) {
    LaunchedEffect(listState, enabled, revision) {
        if (!enabled) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            Triple(info.visibleItemsInfo.lastOrNull()?.index ?: -1, info.totalItemsCount, listState.canScrollForward)
        }
            .filter { it.first >= 0 }
            .first { (last, total, forward) -> !forward || last >= total - 2 }
        onLoadMore()
    }
}
