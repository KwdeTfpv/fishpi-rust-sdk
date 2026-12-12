package dev.fishpi.mobile.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fishpi.mobile.ui.bottomBarContentPadding
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitBadge
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitRadius
import dev.fishpi.mobile.ui.kit.KitSectionHeader
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.kit.KitSkeletonList

internal enum class HomeLayout { A, B, C }
internal data class WorkSnapshot(val greeting: String, val day: String, val status: String, val hours: String, val progress: Float?, val activity: String?, val resting: Boolean = false)
internal data class HomeArticle(val id: String, val title: String, val author: String, val tags: String, val comments: Long, val sticky: Boolean, val perfect: Boolean)
internal data class HomeChat(
    val node: String = "聊天室",
    val topic: String = "",
    val online: Long = 0,
    val connected: Boolean = false,
    val unread: Long = 0,
    val privateUnread: Long = 0,
    val preview: String = "",
)
private fun HomeChat.subtitle(): String = topic.ifBlank { preview }

internal data class HomeSnapshot(
    val work: WorkSnapshot,
    val articles: List<HomeArticle>,
    val loading: Boolean,
    val error: String?,
    val refresh: () -> Unit,
)

@Composable
internal fun HomePage(
    state: HomeSnapshot,
    layout: HomeLayout,
    noticeUnread: Long,
    chat: HomeChat,
    onNotices: () -> Unit,
    onPublish: () -> Unit,
    onOpenDashboard: () -> Unit,
    onAdjustHours: () -> Unit,
    onOpenMarket: () -> Unit,
    onOpenPosts: () -> Unit,
    onOpenHot: () -> Unit,
    onOpenRoom: () -> Unit,
    onOpenPrivate: () -> Unit,
    onOpenArticle: (String) -> Unit,
    feed: @Composable () -> Unit,
) {
    val wide = rememberAppWidth() != AppWidth.Compact
    val insetTop = layout == HomeLayout.C
    val homeList = rememberLazyListState()
    Column(Modifier.fillMaxSize().then(if (insetTop) Modifier.statusBarsPadding() else Modifier)) {
        KitTopBar(
            title = "首页",
            statusBarInset = layout != HomeLayout.C,
            actions = {
                KitIconAction(KitIcons.Edit, "发布", onPublish)
                NoticeAction(noticeUnread, onNotices)
            },
        )
        LazyColumn(
            state = homeList,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Kit.sizes.page,
                end = Kit.sizes.page,
                top = Kit.sizes.section,
                bottom = Kit.sizes.section + bottomBarContentPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(if (layout == HomeLayout.B) Kit.sizes.item else Kit.sizes.section),
        ) {
            item("brief") {
                when (layout) {
                    HomeLayout.A -> HomeFocus(state.work, wide, onOpenDashboard, onAdjustHours)
                    HomeLayout.B -> HomeStrip(state.work, onOpenDashboard, onAdjustHours)
                    HomeLayout.C -> HomeGreeting(state.work, onOpenDashboard, onAdjustHours)
                }
            }
            item("channels") {
                when (layout) {
                    HomeLayout.C -> ChannelRows(chat, onOpenRoom, onOpenPrivate, centered = true)
                    HomeLayout.A -> {
                        ChannelRows(chat, onOpenRoom, onOpenPrivate)
                        KitHairline()
                        ChannelRow(KitIcons.Storefront, "集市", "积分好物", "", 0, onOpenMarket)
                    }
                    else -> {
                        SectionRule("频道")
                        ChannelColumns(chat, onOpenRoom, onOpenPrivate)
                    }
                }
            }
            if (layout != HomeLayout.A) {
                item("shortcuts") {
                    HomeDestinations(onOpenPosts, onOpenMarket, onOpenHot, centered = layout == HomeLayout.C)
                }
            }
            item("latest") { LatestArticles(state, onOpenHot, onOpenArticle, compact = layout == HomeLayout.B, indexed = layout == HomeLayout.A, centered = layout == HomeLayout.C) }
            item("public-feed") { feed() }
        }
    }
}

@Composable
private fun HomeFocus(work: WorkSnapshot, wide: Boolean, onOpen: () -> Unit, onAdjust: () -> Unit) {
    val c = Kit.colors
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(work.day, style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.weight(1f))
            HomePond(Modifier.size(44.dp))
        }
        Text(
            work.greeting,
            Modifier
                .padding(top = KitSpacing.sm)
                .clickable(role = Role.Button, onClickLabel = "查看摸鱼面板", onClick = onOpen),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        work.activity?.takeIf(String::isNotBlank)?.let { activity ->
            Text(
                "今天活跃 $activity",
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(KitSpacing.lg))
        WorkBand(work, onOpen, onAdjust)
        Spacer(Modifier.height(KitSpacing.sm))
        WorkProgress(work, Modifier.fillMaxWidth())
        WorkStatusLine(work)
    }
}

@Composable
private fun WorkStatusLine(work: WorkSnapshot) {
    val c = Kit.colors
    val text = work.status.ifBlank { "在线状态未知" }
    val alert = text.contains("失败") || text.contains("异常") || text.contains("错误") || text.contains("未知")
    Row(
        Modifier.fillMaxWidth().padding(top = KitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(if (alert) c.danger else c.success))
        Text(text, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun WorkBand(work: WorkSnapshot, onOpen: () -> Unit, onAdjust: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Metric(work.progressLabel(), "今日进度", onOpen)
        Metric(if (work.resting) "休息日" else work.hours, "工作时间", onAdjust, alignEnd = true)
    }
}

private fun WorkSnapshot.progressLabel(): String = when {
    resting -> "休息"
    progress != null -> "${(progress.coerceIn(0f, 1f) * 100).toInt()}%"
    else -> "—"
}

@Composable
private fun WorkProgress(work: WorkSnapshot, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    val c = Kit.colors
    val shape = CircleShape
    val labels = remember(work.hours) { work.hours.split('–', '-').map { it.trim() }.takeIf { it.size == 2 && it.none(String::isBlank) } }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        Box(
            Modifier.fillMaxWidth().height(height).clip(shape).background(c.soft).semantics {
                if (work.resting) contentDescription = "今天休息，不计算今日进度"
                else work.progress?.let { progressBarRangeInfo = ProgressBarRangeInfo(it.coerceIn(0f, 1f), 0f..1f) }
            },
        ) {
            if (!work.resting && work.progress != null) {
                Box(
                    Modifier.fillMaxWidth(work.progress.coerceIn(0f, 1f)).fillMaxHeight().clip(shape).background(c.accent),
                )
            }
        }
        if (labels != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(labels[0], style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
            Text(labels[1], style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
        }
    }
}

@Composable
private fun Metric(value: String, label: String, onClick: () -> Unit, alignEnd: Boolean = false) {
    val c = Kit.colors
    Column(
        Modifier
            .clip(RoundedCornerShape(KitRadius.control))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(vertical = KitSpacing.xs),
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.headlineMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
    }
}

@Composable
private fun HomeStrip(work: WorkSnapshot, onOpen: () -> Unit, onAdjust: () -> Unit) {
    val c = Kit.colors
    val percent = work.progressLabel()
    Column(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "查看摸鱼面板", onClick = onOpen)
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("今日摸鱼", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c.muted)
            Box(Modifier.weight(1f))
            Text(work.day, style = MaterialTheme.typography.labelSmall, color = c.muted)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                percent,
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
            )
            Box(Modifier.weight(1f))
            Text(
                work.hours,
                Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "调整摸鱼时间", onClick = onAdjust)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = c.link,
                maxLines = 1,
            )
        }
        WorkProgress(work, Modifier.fillMaxWidth())
        Text(
            listOfNotNull(work.status.takeIf(String::isNotBlank), work.activity?.let { "活跃 $it" }).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HomeGreeting(work: WorkSnapshot, onOpen: () -> Unit, onAdjust: () -> Unit) {
    val c = Kit.colors
    Column(
        Modifier.fillMaxWidth().padding(top = KitSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        Text(work.day, style = MaterialTheme.typography.labelMedium, color = c.muted, maxLines = 1)
        Text(
            work.greeting,
            Modifier.clickable(role = Role.Button, onClickLabel = "查看摸鱼面板", onClick = onOpen),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = listOfNotNull(work.status.takeIf(String::isNotBlank), work.activity?.let { "今天活跃 $it" }).joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(meta, style = MaterialTheme.typography.bodySmall, color = c.muted, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.padding(top = KitSpacing.xs), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            Text(
                work.hours,
                Modifier.clip(CircleShape).background(c.soft)
                    .clickable(role = Role.Button, onClickLabel = "调整摸鱼时间", onClick = onAdjust)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = c.link,
                maxLines = 1,
            )
            Text("今日进度", style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
            Text(
                work.progressLabel(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = c.accent,
                maxLines = 1,
            )
        }
        WorkProgress(work, Modifier.fillMaxWidth().padding(top = KitSpacing.xs), height = 5.dp)
    }
}

@Composable
private fun CenteredTitle(label: String) {
    val c = Kit.colors
    Column(Modifier.fillMaxWidth().padding(top = KitSpacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
        KitHairline(Modifier.fillMaxWidth(0.3f))
        Text(
            label,
            Modifier.padding(top = KitSpacing.sm),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = c.muted,
            letterSpacing = 2.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun ChannelColumns(chat: HomeChat, onOpenRoom: () -> Unit, onOpenPrivate: () -> Unit) {
    val c = Kit.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.md), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "进入聊天室", onClick = onOpenRoom),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("聊天室", style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.weight(1f))
                if (chat.unread > 0) KitBadge(if (chat.unread > 99) "99+" else chat.unread.toString(), c.accent, filled = true)
            }
            Text(
                if (chat.online > 0) "${chat.online} 人在线" else if (chat.connected) "已连接" else "未连接",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            val subtitle = chat.subtitle()
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.width(1.dp).height(44.dp).background(c.outline))
        Column(
            Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "打开私信", onClick = onOpenPrivate),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("私信", style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.weight(1f))
                if (chat.privateUnread > 0) KitBadge(if (chat.privateUnread > 99) "99+" else chat.privateUnread.toString(), c.accent, filled = true)
            }
            Text(
                if (chat.privateUnread > 0) "${chat.privateUnread} 条未读" else "暂无未读",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text("一对一对话", style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1)
        }
    }
}

@Composable
private fun ChannelRows(chat: HomeChat, onOpenRoom: () -> Unit, onOpenPrivate: () -> Unit, centered: Boolean = false) {
    val c = Kit.colors
    Column(Modifier.fillMaxWidth()) {
        if (centered) CenteredTitle("频道")
        ChannelRow(
            icon = KitIcons.Chat,
            title = "聊天室",
            meta = listOfNotNull(
                if (chat.connected) "已连接" else "未连接",
                chat.online.takeIf { it > 0 }?.let { "$it 人在线" },
            ).joinToString(" · "),
            subtitle = chat.subtitle(),
            unread = chat.unread,
            onClick = onOpenRoom,
        )
        KitHairline()
        ChannelRow(
            icon = KitIcons.ChatBubbleOutline,
            title = "私信",
            meta = "一对一对话",
            subtitle = "",
            unread = chat.privateUnread,
            onClick = onOpenPrivate,
        )
    }
}

@Composable
private fun ChannelRow(icon: ImageVector, title: String, meta: String, subtitle: String, unread: Long, onClick: () -> Unit) {
    val c = Kit.colors
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = if (unread > 0) c.link else c.muted, maxLines = 1)
                }
            }
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (unread > 0) KitBadge(if (unread > 99) "99+" else unread.toString(), c.accent, filled = true)
    }
}

@Composable
private fun SectionRule(label: String) {
    val c = Kit.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        KitHairline()
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = c.muted)
    }
}

@Composable
private fun HomeDestinations(
    onOpenPosts: () -> Unit,
    onOpenMarket: () -> Unit,
    onOpenHot: () -> Unit,
    centered: Boolean,
) {
    val c = Kit.colors
    val items = listOf(
        Triple("帖子", "全部主题", onOpenPosts),
        Triple("集市", "积分好物", onOpenMarket),
        Triple("热帖", "今日热议", onOpenHot),
    )
    if (centered) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            CenteredTitle("入口")
            Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                items.forEachIndexed { index, (label, _, action) ->
                    if (index > 0) Text("·", style = MaterialTheme.typography.labelSmall, color = c.outline)
                    Text(
                        label,
                        Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = action).padding(horizontal = 6.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = c.link,
                        maxLines = 1,
                    )
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        KitHairline()
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { (label, detail, action) ->
                Column(
                    Modifier
                        .clickable(role = Role.Button, onClickLabel = label, onClick = action)
                        .padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(detail, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
                }
            }
        }
        KitHairline()
    }
}

@Composable
private fun LatestArticles(state: HomeSnapshot, onOpenHot: () -> Unit, open: (String) -> Unit, compact: Boolean = false, indexed: Boolean = true, centered: Boolean = false) {
    val c = Kit.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        if (centered) {
            CenteredTitle("最新帖子")
            KitTextAction("查看全部", onOpenHot, compact = true)
        } else {
            KitSectionHeader("最新帖子", actionLabel = "查看全部", onAction = onOpenHot)
        }
        if (state.loading && state.articles.isEmpty()) KitSkeletonList(rows = 3, avatar = false)
        state.error?.let { KitEmpty("帖子加载失败", it, "重试", state.refresh) }
        if (!state.loading && state.error == null && state.articles.isEmpty()) {
            KitEmpty("暂无帖子", actionLabel = "刷新", onAction = state.refresh)
        }
        state.articles.take(3).forEachIndexed { index, article ->
            if (index > 0) KitHairline()
            Row(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button) { open(article.id) }
                    .padding(vertical = if (compact) 10.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                verticalAlignment = Alignment.Top,
            ) {
                if (indexed) {
                    Text(
                        (index + 1).toString().padStart(2, '0'),
                        Modifier.width(28.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted,
                        maxLines = 1,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (article.sticky || article.perfect) {
                        Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                            if (article.sticky) KitBadge("置顶", c.accent, filled = true)
                            if (article.perfect) KitBadge("优选", c.accent)
                        }
                    }
                    Text(
                        article.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = if (compact) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(article.author, "${article.comments} 回复", article.tags.takeIf { it.isNotBlank() }?.let { "#$it" })
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun WorkHero(work: WorkSnapshot, wide: Boolean, onOpen: () -> Unit, onAdjust: () -> Unit) {
    HomeFocus(work, wide, onOpen, onAdjust)
}

