package dev.fishpi.mobile.ui.market

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.ui.kit.*

internal data class MarketCard(val id: Long, val title: String, val subtitle: String, val description: String, val badge: String, val price: String, val count: Int, val owned: Boolean = false, val installed: Boolean = false, val updatable: Boolean = false, val status: String = "", val action: String = "", val actionBusy: Boolean = false, val actionEnabled: Boolean = true)

@Composable
internal fun MarketList(title: String, tab: String, tabs: List<String>, onTab: (String) -> Unit, query: String, search: (String) -> Unit, cards: List<MarketCard>, scroll: LazyListState, loading: Boolean, error: String?, hasMore: Boolean, reload: () -> Unit, more: () -> Unit, select: (Long) -> Unit, act: (Long) -> Unit, upload: () -> Unit, managePlugins: () -> Unit, back: () -> Unit, authenticated: Boolean, draftActions: @Composable (Long) -> Unit) {
    KitPageColumn {
        Column(Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.xs), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitIconAction(KitIcons.ChevronLeft, "返回", back)
                Column(Modifier.weight(1f)) {
                    KitSectionHeader(title)
                    Text("主题与插件，一次逛完", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                }
                KitIconAction(KitIcons.Extension, "插件管理", managePlugins)
                KitIconAction(KitIcons.UploadSimple, "投稿", upload, enabled = authenticated)
            }
            KitTextField(
                value = query,
                onValueChange = search,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = "搜索$tab",
            )
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                tabs.forEach { label ->
                    KitChip(label, tab == label, { onTab(label) })
                }
            }
        }
        LazyColumn(state = scroll, contentPadding = PaddingValues(start = Kit.sizes.page, end = Kit.sizes.page, top = KitSpacing.sm, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    KitSectionHeader(if (tab == "草稿") "我的投稿草稿" else if (tab == "已购") "我的藏品" else "发现$tab", Modifier.weight(1f))
                    if (cards.isNotEmpty()) Text("${cards.size} 项", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                    KitIconAction(KitIcons.Refresh, "刷新", reload, enabled = !loading)
                }
            }
            if (loading && cards.isEmpty()) item { KitSkeletonList(rows = 3, avatar = false) }
            if (error != null) item { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) { KitEmpty("未能加载", error, "重试", reload) } }
            if (cards.isEmpty() && !loading && error == null) item { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) { KitEmpty(if (query.isBlank()) "暂无${tab}项目" else "未找到匹配项目", if (tab == "草稿") "投稿后可在这里继续编辑。" else null) } }
            itemsIndexed(cards, key = { _, item -> item.id }) { index, item ->
            MarketCardView(item, tab, index == cards.lastIndex, { select(item.id) }, draftActions, { act(item.id) })
        }
            if (hasMore) item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { KitIconAction(KitIcons.KeyboardArrowDown, "加载更多", more, enabled = !loading) } }
        }
    }
}

@Composable
private fun MarketCardView(item: MarketCard, tab: String, last: Boolean, onClick: () -> Unit, draftActions: @Composable (Long) -> Unit, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = KitSpacing.md)) {
        Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (item.description.isNotBlank()) {
            Text(item.description, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val status = when {
            item.installed -> if (item.updatable) "可更新" else "已安装"
            item.owned -> "已拥有"
            else -> item.status
        }
        val meta = listOf(item.badge, item.subtitle, if (item.count > 0) "${item.count} 人获取" else "", status).filter(String::isNotBlank).joinToString(" · ")
        Row(
            Modifier.fillMaxWidth().padding(top = KitSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            Text(meta.ifBlank { "—" }, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.price.isNotBlank()) {
                Text(item.price, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.text, maxLines = 1)
            }
            if (tab != "草稿" && item.action.isNotBlank()) {
                KitTextAction(item.action, onAction, enabled = item.actionEnabled && !item.actionBusy, compact = true)
            }
        }
        if (tab == "草稿") {
            Row(Modifier.fillMaxWidth().padding(top = KitSpacing.xs), horizontalArrangement = Arrangement.End) { draftActions(item.id) }
        }
        if (!last) KitHairline(Modifier.padding(top = KitSpacing.sm))
    }
}

@Composable
internal fun MarketConfirm(title: String, detail: String, label: String, dismiss: () -> Unit, confirm: () -> Unit) {
    KitDialog(onDismissRequest = dismiss, title = title, actions = {
        KitTextAction("取消", dismiss, compact = true)
        KitTextAction(label, confirm, compact = true)
    }) { Text(detail) }
}


