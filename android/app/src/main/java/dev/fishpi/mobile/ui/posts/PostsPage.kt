package dev.fishpi.mobile.ui.posts

import dev.fishpi.mobile.ui.bottomBarContentPadding
import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.background
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitBadge
import dev.fishpi.mobile.ui.kit.KitCard
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitIconTile
import dev.fishpi.mobile.ui.kit.KitProgressBar
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitStatBadge
import dev.fishpi.mobile.ui.kit.KitTextField
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.shell.HomeLayout
import dev.fishpi.mobile.ui.shell.NoticeAction
import dev.fishpi.mobile.ui.kit.KitSkeletonList

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostsPage(
    state: PostsState,
    listState: LazyGridState,
    layout: HomeLayout,
    active: Boolean,
    noticeUnread: Long,
    onNotice: () -> Unit,
    onDrafts: () -> Unit,
    onWrite: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onChangeFilter: (String) -> Unit,
    onChangeTagInput: (String) -> Unit,
    onApplyTag: (String) -> Unit,
    onOpenPost: (String) -> Unit,
) {
    val articles = state.articles
    val canChange = active && !state.list.isLoading && !state.list.isLoadingMore
    val canPage = active && articles.isNotEmpty() && state.list.canLoadMore && state.list.error == null
    var showTag by rememberSaveable { mutableStateOf(false) }
    var showingFilter by rememberSaveable { mutableStateOf(state.filter.key) }
    var showingTag by rememberSaveable { mutableStateOf(state.appliedTag) }
    LaunchedEffect(listState, state.filter.key, state.appliedTag) {
        if (showingFilter != state.filter.key || showingTag != state.appliedTag) {
            listState.scrollToItem(0)
            showingFilter = state.filter.key
            showingTag = state.appliedTag
        }
    }
    LaunchedEffect(listState, canPage, articles.size) {
        if (canPage) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
                .collect { last ->
                    if (last != null && last >= articles.lastIndex - 3) onLoadMore()
                }
        }
    }
    val applyTag: (String) -> Unit = { tag ->
        if (canChange && tag.trim() != state.appliedTag) {
            onApplyTag(tag)
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        KitTopBar("帖子", actions = {
            KitIconAction(KitIcons.FolderOpen, "草稿箱", onDrafts)
            NoticeAction(noticeUnread, onNotice)
            KitIconTile(
                KitIcons.Edit,
                Kit.colors.accent,
                size = 40.dp,
                shape = RoundedCornerShape(13.dp),
                filled = true,
                contentDescription = "发帖",
                onClick = onWrite,
            )
        })
        PostsFilters(
            filters = state.availableFilters,
            selectedKey = state.filter.key,
            enabled = canChange,
            layout = layout,
            tagOpen = showTag,
            onToggleTag = { showTag = !showTag },
            onRefresh = onRefresh,
            onSelect = { key -> if (key != state.filter.key) onChangeFilter(key) },
        )
        if (showTag) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KitTextField(
                    state.tagInput,
                    onChangeTagInput,
                    modifier = Modifier.weight(1f),
                    label = "标签",
                    singleLine = true,
                )
                KitTextAction(
                    "应用",
                    enabled = canChange && state.tagInput.isNotBlank(),
                    compact = true,
                    onClick = {
                        applyTag(state.tagInput)
                        showTag = false
                    },
                )
            }
        }
        if (state.appliedTag.isNotBlank()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(enabled = canChange, role = Role.Button, onClickLabel = "清除标签筛选", onClick = { applyTag("") })
                    .padding(horizontal = Kit.sizes.page),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "标签 #${state.appliedTag}",
                    Modifier.weight(1f),
                    color = Kit.colors.muted,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "清除",
                    color = Kit.colors.accent,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        KitHairline()
        PullToRefreshBox(
            isRefreshing = state.list.isLoading && !state.list.isEmpty,
            onRefresh = { if (canChange) onRefresh() },
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            PostsList(
                articles = articles,
                list = state.list,
                listState = listState,
                layout = layout,
                hot = state.filter.label.contains("热"),
                canChange = canChange,
                hasTag = state.appliedTag.isNotBlank(),
                gap = 0.dp,
                contentPadding = PaddingValues(
            start = Kit.sizes.page,
            end = Kit.sizes.page,
            top = KitSpacing.xs,
            bottom = KitSpacing.xs + bottomBarContentPadding(),
        ),
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
                onOpenPost = onOpenPost,
                onTag = applyTag,
            )
        }
    }
}

@Composable
private fun PostsFilters(
    filters: List<PostsFilter>,
    selectedKey: String,
    enabled: Boolean,
    layout: HomeLayout,
    tagOpen: Boolean,
    onToggleTag: () -> Unit,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(if (layout == HomeLayout.A) 18.dp else KitSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            filters.forEach { filter ->
                val selected = filter.key == selectedKey
                if (layout == HomeLayout.A) {
                    FilterTab(filter.label, selected, enabled) { if (!selected) onSelect(filter.key) }
                } else {
                    FilterPill(filter.label, selected, enabled) { if (!selected) onSelect(filter.key) }
                }
            }
        }
        FilterIcon(KitIcons.FilterList, if (tagOpen) "收起标签筛选" else "标签筛选", tagOpen, true, onToggleTag)
    }
}

@Composable
private fun FilterTab(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.heightIn(min = 44.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            Text(
                label,
                modifier = Modifier.padding(bottom = 8.dp),
                color = if (selected) Kit.colors.accent else Kit.colors.muted,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
            )
            if (selected) {
                Box(Modifier.matchParentSize()) {
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Kit.colors.accent),
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        Modifier.minimumInteractiveComponentSize().heightIn(min = 36.dp).clip(shape)
            .background(if (selected) Kit.colors.accent else Kit.colors.surface)
            .border(1.dp, if (selected) Kit.colors.accent else Kit.colors.outlineStrong, shape)
            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Kit.colors.primaryText else Kit.colors.text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun FilterIcon(icon: ImageVector, description: String, active: Boolean, enabled: Boolean, onClick: () -> Unit) {
    KitIconTile(
        icon = icon,
        tint = if (active) Kit.colors.accent else Kit.colors.muted,
        size = 40.dp,
        shape = RoundedCornerShape(13.dp),
        filled = active,
        contentDescription = description,
        onClick = if (enabled) onClick else null,
    )
}

@Composable
private fun PostsList(
    articles: List<PostSummary>,
    list: PostsListStatus,
    listState: LazyGridState,
    layout: HomeLayout,
    hot: Boolean,
    canChange: Boolean,
    hasTag: Boolean,
    gap: Dp,
    contentPadding: PaddingValues,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenPost: (String) -> Unit,
    onTag: (String) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(1),
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = if (gap > 0.dp) Arrangement.spacedBy(gap) else Arrangement.Top,
    ) {
        if (articles.isEmpty()) {
            item(key = "posts-state") {
                when {
                    list.isLoading -> PostsLoading("加载帖子…")
                    list.error != null -> KitEmpty("加载帖子失败", list.error, "重试") { onRefresh() }
                    else -> KitEmpty(if (hasTag) "没有符合此标签的帖子" else "暂无帖子")
                }
            }
        }
        itemsIndexed(
            items = articles,
            key = { index, item -> "post:${item.id.ifBlank { index.toString() }}" },
            contentType = { index, _ ->
                when {
                    layout == HomeLayout.C -> "row"
                    layout == HomeLayout.B && index == 0 -> "lead"
                    else -> "card"
                }
            },
        ) { index, article ->
            PostCard(
                article = article,
                layout = layout,
                featured = layout == HomeLayout.B && index == 0,
                hot = hot,
                index = index,
                onOpen = { onOpenPost(article.id) },
                onTag = onTag,
                canChange = canChange,
            )
        }
        if (articles.isNotEmpty() && (list.isLoadingMore || list.error != null)) {
            item(key = "posts-more") {
                if (list.isLoadingMore) PostsLoading("加载更多…") else {
                    KitEmpty("续页未加载", list.error, "重试") { onLoadMore() }
                }
            }
        }
    }
}


private val tagSeparators = Regex("[,，、]")

@Composable
private fun PostCard(
    article: PostSummary,
    layout: HomeLayout,
    featured: Boolean,
    hot: Boolean,
    index: Int,
    onOpen: () -> Unit,
    onTag: (String) -> Unit,
    canChange: Boolean,
) {
    val compact = layout == HomeLayout.B && !featured
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = "阅读帖子", onClick = onOpen)
                .padding(vertical = if (featured) KitSpacing.lg else KitSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            if (hot) {
                Text(
                    (index + 1).toString().padStart(2, '0'),
                    Modifier.width(24.dp).padding(top = 2.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (index < 3) FontWeight.Bold else FontWeight.Medium,
                    color = if (index < 3) Kit.colors.accent else Kit.colors.muted,
                    maxLines = 1,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)) {
                if (article.sticky || article.perfect) {
                    Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                        if (article.sticky) KitBadge("置顶", Kit.colors.accent, filled = true)
                        if (article.perfect) KitBadge("优选", Kit.colors.accent, filled = false)
                    }
                }
                Text(
                    article.title,
                    color = Kit.colors.text,
                    style = if (featured) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
                    fontWeight = if (featured) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (article.preview.isNotBlank()) {
                    Text(
                        article.preview,
                        color = Kit.colors.muted,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = if (compact) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val tags = article.tags.split(tagSeparators).map(String::trim).filter(String::isNotBlank)
                if (tags.isNotEmpty()) {
                    Text(
                        tags.joinToString("  ") { "#$it" },
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(enabled = canChange, role = Role.Button, onClickLabel = "按标签筛选") { onTag(tags.first()) }
                            .padding(vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Kit.colors.link,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PostFooter(article)
            }
        }
        KitHairline()
    }
}

@Composable
private fun PostFooter(article: PostSummary) {
    val c = Kit.colors
    Row(
        Modifier.padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (article.avatar.isNotBlank()) {
            AsyncImage(
                model = article.avatar,
                imageLoader = rememberFishPiImageLoader(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(16.dp).clip(CircleShape),
            )
        }
        val attribution = listOf(article.author, article.time).filter(String::isNotBlank).joinToString(" · ")
        if (attribution.isNotEmpty()) {
            Text(attribution, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Spacer(Modifier.weight(1f))
        }
        Icon(KitIcons.Chat, contentDescription = "回复", tint = c.muted, modifier = Modifier.size(12.dp))
        Text(article.commentCount.toString(), style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
        Icon(KitIcons.Eye, contentDescription = "浏览", tint = c.muted, modifier = Modifier.size(12.dp))
        Text(article.viewCount.toString(), style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
    }
}

@Composable
private fun PostsLoading(label: String) {
    KitSkeletonList(rows = 3, avatar = false, modifier = Modifier.padding(vertical = Kit.sizes.item))
}
