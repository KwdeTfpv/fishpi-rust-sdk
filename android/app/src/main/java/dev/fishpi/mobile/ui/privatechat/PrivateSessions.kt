package dev.fishpi.mobile.ui.privatechat

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.fishpi.mobile.domain.privatechat.InboxRow
import dev.fishpi.mobile.domain.privatechat.InboxState
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.kit.*
import kotlinx.coroutines.flow.collect

@Composable
internal fun PrivateSessions(state: InboxState, onOpen: (String) -> Unit, refresh: () -> Unit, more: () -> Unit, back: () -> Unit) {
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        KitTopBar("私信", back) { KitIconAction(KitIcons.Refresh, "刷新会话", { if (!state.loading) refresh() }, tint = if (state.loading) Kit.colors.muted else Kit.colors.text) }
        if (state.loading && state.rows.isEmpty()) KitSkeletonList(rows = 4, avatar = true)
        state.error?.let { PrivateHint(it, "重试", refresh) }
        val listState = rememberLazyListState()
        val loadMore by rememberUpdatedState(more)
        val pending by rememberUpdatedState(state.page in 1L until state.pages && !state.paging && !state.loading && state.error == null)
        LaunchedEffect(listState, state.rows.size) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .collect { last -> if (pending && last >= listState.layoutInfo.totalItemsCount - 2) loadMore() }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
        ) {
            itemsIndexed(state.rows, key = { _, row -> row.key }) { index, row ->
                PrivateSessionRow(row, showDivider = index < state.rows.lastIndex) { onOpen(row.peer) }
            }
            if (state.rows.size == 1 && !state.loading && state.error == null) item {
                Box(Modifier.fillMaxWidth().padding(KitSpacing.xl)) { KitEmpty("还没有其他会话") }
            }
        }
    }
}

@Composable
internal fun PrivateSessionRow(row: InboxRow, showDivider: Boolean = true, open: () -> Unit) {
    val title = row.title; val c = Kit.colors
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(onClickLabel = "打开与 $title 的私信", onClick = open)
                .padding(vertical = KitSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(c.soft),
                contentAlignment = Alignment.Center,
            ) {
                Text(title.take(1), color = c.muted, style = MaterialTheme.typography.titleMedium)
                if (row.avatar.isNotBlank()) AsyncImage(model = row.avatar, imageLoader = rememberFishPiImageLoader(),
                    contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = c.text)
                Text(row.preview,
                    color = c.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                row.timeLabel?.let { Text(it, color = c.muted, style = MaterialTheme.typography.labelSmall) }
                if (row.unread > 0) {
                    Box(Modifier.semantics { contentDescription = "${row.unread} 条未读" }) {
                        KitBadge(if (row.unread > 99L) "99+" else row.unread.toString(), c.accent, filled = true)
                    }
                }
            }
        }
        if (showDivider) KitHairline(startIndent = 56.dp)
    }
}

@Composable
internal fun PrivateHint(text: String, action: String, onClick: () -> Unit) {
    val c = Kit.colors
    val danger = Regex("失败|错误|未知|无法|异常").containsMatchIn(text)
    Row(
        Modifier.fillMaxWidth().padding(start = Kit.sizes.page, end = KitSpacing.sm, top = KitSpacing.xs, bottom = KitSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(if (danger) c.danger else c.muted))
        Text(
            text,
            Modifier.weight(1f).padding(horizontal = KitSpacing.sm),
            color = if (danger) c.danger else c.muted,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        KitTextAction(action, onClick, compact = true)
    }
}
