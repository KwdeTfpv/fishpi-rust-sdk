package dev.fishpi.mobile.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fishpi.mobile.feature.home.HomeAction
import dev.fishpi.mobile.feature.home.HotComments
import dev.fishpi.mobile.shared.content.safeWebSource
import dev.fishpi.mobile.compat.feed.FeedImage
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
internal data class WorkSnapshot(val greeting: String, val day: String, val status: String, val hours: String, val progress: Float?, val activity: String?, val resting: Boolean = false, val activityValue: Float? = null)
private fun WorkSnapshot.activityFraction(): Float = ((activityValue ?: 0f) / 100f).coerceIn(0f, 1f)
private fun WorkSnapshot.activityProgressLabel(): String = activity?.takeIf(String::isNotBlank)?.let { "$it / 100" } ?: "—"
internal data class HomeArticle(val id: String, val title: String, val author: String, val tags: String, val comments: Long, val sticky: Boolean, val perfect: Boolean, val nickname: String = "", val avatar: String = "", val preview: String = "", val views: Long = 0)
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
    val hotComments: HotComments,
    val dispatch: (HomeAction) -> Unit,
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
    onOpenComment: (String, String) -> Unit,
    onAllComments: () -> Unit,
    feed: @Composable () -> Unit,
) {
    val wide = rememberAppWidth() != AppWidth.Compact
    val insetTop = layout == HomeLayout.C
    val terminal = layout == HomeLayout.B
    val fullBleed = terminal || layout == HomeLayout.A
    val pageInset = Modifier.padding(horizontal = Kit.sizes.page)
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
                start = if (fullBleed) 0.dp else Kit.sizes.page,
                end = if (fullBleed) 0.dp else Kit.sizes.page,
                top = if (terminal) 0.dp else Kit.sizes.section,
                bottom = Kit.sizes.section + bottomBarContentPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(if (terminal || layout == HomeLayout.A) 20.dp else Kit.sizes.section),
        ) {
            if (terminal) {
                item("hero") {
                    Column(Modifier.fillMaxWidth()) {
                        HomeStrip(state.work, onOpenDashboard, onAdjustHours)
                        BLauncher(chat, onOpenRoom, onOpenPrivate, onOpenPosts, onOpenMarket, onOpenHot)
                    }
                }
                item("hot-comments") { HomeHotComments(state.hotComments, layout, state.dispatch, onOpenComment, onOpenArticle, onAllComments) }
                item("public-feed") { feed() }
                item("latest") {
                    LatestArticles(state, onOpenHot, onOpenArticle, compact = true, indexed = false, centered = false)
                }
            } else {
                item("brief") {
                    when (layout) {
                        HomeLayout.A -> Box(pageInset) { HomeFocus(state.work, wide, onOpenDashboard, onAdjustHours) }
                        HomeLayout.C -> HomeGreeting(state.work, onOpenDashboard, onAdjustHours)
                        HomeLayout.B -> Unit
                    }
                }
                item("channels") {
                    when (layout) {
                        HomeLayout.C -> ChannelRows(chat, onOpenRoom, onOpenPrivate, centered = true)
                        HomeLayout.A -> ACommunityStrip(chat, onOpenRoom, onOpenPrivate, onOpenMarket)
                        HomeLayout.B -> Unit
                    }
                }
                if (layout == HomeLayout.C) {
                    item("shortcuts") {
                        HomeDestinations(onOpenPosts, onOpenMarket, onOpenHot)
                    }
                }
                item("hot-comments") {
                    Box(if (fullBleed) pageInset else Modifier) {
                        HomeHotComments(state.hotComments, layout, state.dispatch, onOpenComment, onOpenArticle, onAllComments)
                    }
                }
                if (layout == HomeLayout.A) {
                    item("public-feed") { Box(pageInset) { feed() } }
                    item("latest") { Box(pageInset) { LatestArticles(state, onOpenHot, onOpenArticle, compact = false, indexed = true, centered = false) } }
                } else {
                    item("latest") { LatestArticles(state, onOpenHot, onOpenArticle, compact = false, indexed = false, centered = layout == HomeLayout.C) }
                    item("public-feed") { feed() }
                }
            }
        }
    }
}

@Composable
private fun HomeFocus(work: WorkSnapshot, wide: Boolean, onOpen: () -> Unit, onAdjust: () -> Unit, openLabel: String = "进入摸鱼面板") {
    val c = Kit.colors
    val activity = work.activity?.takeIf(String::isNotBlank)
    val statusAlert = work.status.let { it.contains("失败") || it.contains("异常") || it.contains("错误") || it.contains("未知") }
    val fraction = work.activityFraction()
    val activityAvailable = work.activityValue != null
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(KitRadius.card))
            .background(c.accent.copy(alpha = 0.09f)),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = openLabel, onClick = onOpen)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(work.day, Modifier.weight(0.85f), style = MaterialTheme.typography.labelMedium, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (work.status.isNotBlank()) {
                    Row(Modifier.weight(1.15f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (statusAlert) c.danger else c.success))
                        Text(
                            work.status,
                            Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.labelMedium,
                            color = c.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    work.greeting,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp, lineHeight = 32.sp),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                HomePond(Modifier.size(if (wide) 86.dp else 74.dp))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("当前活跃", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c.muted, maxLines = 1)
                    Text(
                        activity ?: "—",
                        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 40.sp, lineHeight = 44.sp),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.5).sp,
                        color = if (activity != null) c.accent else c.muted,
                        maxLines = 1,
                    )
                }
                Column(Modifier.padding(bottom = 2.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("活跃度进度", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c.muted, maxLines = 1)
                    Text(
                        work.activityProgressLabel(),
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 20.sp, lineHeight = 24.sp),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.5).sp,
                        color = c.muted,
                        maxLines = 1,
                    )
                }
            }
            Box(
                Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.16f)).semantics {
                    if (activityAvailable) {
                        contentDescription = "活跃度进度"
                        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    }
                },
            ) {
                if (activityAvailable) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(CircleShape).background(c.accent))
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                Text(openLabel, style = MaterialTheme.typography.labelSmall, color = c.accent, maxLines = 1)
                Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = "调整摸鱼时间", onClick = onAdjust)
                .padding(horizontal = 14.dp)
                .heightIn(min = 42.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                work.hours,
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("调整时间", style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
            Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = c.muted, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun WorkHeroPlain(work: WorkSnapshot, wide: Boolean, onOpen: () -> Unit, onAdjust: () -> Unit) {
    val c = Kit.colors
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(work.day, style = MaterialTheme.typography.labelMedium, color = c.muted, maxLines = 1)
                Text(
                    work.greeting,
                    Modifier
                        .padding(top = 6.dp)
                        .clickable(role = Role.Button, onClickLabel = "查看摸鱼面板", onClick = onOpen),
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, lineHeight = 34.sp),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HomePond(Modifier.size(if (wide) 96.dp else 72.dp))
        }
        Spacer(Modifier.height(KitSpacing.md))
        WorkBand(work, onOpen)
        Spacer(Modifier.height(KitSpacing.sm))
        WorkProgress(work, Modifier.fillMaxWidth(), onAdjust = onAdjust)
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
private fun WorkBand(work: WorkSnapshot, onOpen: () -> Unit) {
    val c = Kit.colors
    val activity = work.activity?.takeIf(String::isNotBlank)
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Metric(
            activity ?: "—",
            "当前活跃",
            onOpen,
            valueColor = if (activity != null) c.accent else c.muted,
            valueSize = 32.sp,
        )
        Metric(work.activityProgressLabel(), "活跃度进度", onOpen, alignEnd = true, valueColor = c.muted, valueSize = 22.sp)
    }
}

@Composable
private fun WorkProgress(work: WorkSnapshot, modifier: Modifier = Modifier, height: Dp = 6.dp, onAdjust: (() -> Unit)? = null) {
    val c = Kit.colors
    val shape = CircleShape
    val labels = remember(work.hours) { work.hours.split('–', '-').map { it.trim() }.takeIf { it.size == 2 && it.none(String::isBlank) } }
    val fraction = work.activityFraction()
    val activityAvailable = work.activityValue != null
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        Box(
            Modifier.fillMaxWidth().height(height).clip(shape).background(c.soft).semantics {
                if (activityAvailable) {
                    contentDescription = "活跃度进度"
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                }
            },
        ) {
            if (activityAvailable) {
                Box(
                    Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(shape).background(c.accent),
                )
            }
        }
        if (labels != null) {
            val rowModifier = if (onAdjust != null) {
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = "调整摸鱼时间", onClick = onAdjust)
                    .heightIn(min = 48.dp)
            } else {
                Modifier.fillMaxWidth()
            }
            Row(rowModifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(labels[0], style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
                Text(labels[1], style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Metric(value: String, label: String, onClick: () -> Unit, alignEnd: Boolean = false, valueColor: Color? = null, valueSize: TextUnit = 28.sp) {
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
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = valueSize, lineHeight = valueSize * 1.15f),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            color = valueColor ?: c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
    }
}

@Composable
private fun HomeStrip(work: WorkSnapshot, onOpen: () -> Unit, onAdjust: () -> Unit) {
    val c = Kit.colors
    val ink = c.primaryText
    val shape = RoundedCornerShape(Kit.sizes.selector)
    val activity = work.activity?.takeIf(String::isNotBlank)
    val fraction = ((work.activityValue ?: 0f) / 100f).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth()
                .background(c.accent)
                .clickable(role = Role.Button, onClickLabel = "查看摸鱼面板", onClick = onOpen)
                .padding(horizontal = Kit.sizes.page, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "今日摸鱼",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = ink,
                    maxLines = 1,
                )
                Box(Modifier.weight(1f))
                Text(
                    work.day,
                    style = MaterialTheme.typography.labelSmall,
                    color = ink.copy(alpha = 0.78f),
                    maxLines = 1,
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(
                        activity ?: "—",
                        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 52.sp, lineHeight = 56.sp),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-2).sp,
                        color = if (activity != null) ink else ink.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("当前活跃", style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.78f), maxLines = 1)
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        if (activity != null) "$activity / 100" else "—",
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 30.sp),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = ink,
                        maxLines = 1,
                    )
                    Text("活跃度进度", style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.78f), maxLines = 1)
                }
            }
            Box(
                Modifier.fillMaxWidth().height(6.dp)
                    .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }
                    .background(ink.copy(alpha = 0.24f), shape),
            ) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(ink, shape))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.22f)))
            Row(
                Modifier.fillMaxWidth()
                    .clip(shape)
                    .clickable(role = Role.Button, onClickLabel = "调整摸鱼时间", onClick = onAdjust)
                    .heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    work.hours,
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    color = ink.copy(alpha = 0.88f),
                    maxLines = 1,
                )
                if (work.status.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        work.status,
                        style = MaterialTheme.typography.labelSmall,
                        color = ink.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.weight(1f))
                Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = ink.copy(alpha = 0.78f), modifier = Modifier.size(16.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(c.text))
    }
}

@Composable
private fun BLauncher(
    chat: HomeChat,
    onOpenRoom: () -> Unit,
    onOpenPrivate: () -> Unit,
    onOpenPosts: () -> Unit,
    onOpenMarket: () -> Unit,
    onOpenHot: () -> Unit,
) {
    val c = Kit.colors
    Column(Modifier.fillMaxWidth().background(c.surface)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            BLaunchItem(
                icon = KitIcons.Chat,
                label = "聊天室",
                meta = when {
                    chat.unread > 0 -> "${chat.unread} 未读"
                    chat.online > 0 -> "${chat.online} 在线"
                    chat.connected -> "已连接"
                    else -> "未连接"
                },
                highlight = chat.unread > 0,
                onClick = onOpenRoom,
            )
            BLaunchDivider()
            BLaunchItem(
                icon = KitIcons.ChatBubbleOutline,
                label = "私信",
                meta = if (chat.privateUnread > 0) "${chat.privateUnread} 未读" else "一对一",
                highlight = chat.privateUnread > 0,
                onClick = onOpenPrivate,
            )
            BLaunchDivider()
            BLaunchItem(KitIcons.Newspaper, "帖子", "全部主题", highlight = false, onClick = onOpenPosts)
            BLaunchDivider()
            BLaunchItem(KitIcons.Storefront, "集市", "积分好物", highlight = false, onClick = onOpenMarket)
            BLaunchDivider()
            BLaunchItem(KitIcons.ThumbUp, "热帖", "今日热议", highlight = false, onClick = onOpenHot)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.outlineStrong.copy(alpha = 0.5f)))
    }
}

@Composable
private fun BLaunchDivider() {
    val c = Kit.colors
    Box(Modifier.width(1.dp).height(44.dp).background(c.outlineStrong.copy(alpha = 0.32f)))
}

@Composable
private fun RowScope.BLaunchItem(icon: ImageVector, label: String, meta: String, highlight: Boolean, onClick: () -> Unit) {
    val c = Kit.colors
    val shape = RoundedCornerShape(Kit.sizes.selector)
    Column(
        Modifier.weight(1f)
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(28.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1)
            Text(
                meta,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
                color = if (highlight) c.accent else c.muted,
                maxLines = 1,
            )
        }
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
        Column(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "查看摸鱼面板", onClick = onOpen),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            Text(work.day, style = MaterialTheme.typography.labelMedium, color = c.muted, maxLines = 1)
            Text(
                work.greeting,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (work.status.isNotBlank()) {
                Text(work.status, style = MaterialTheme.typography.bodySmall, color = c.muted, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val activity = work.activity?.takeIf(String::isNotBlank)
            Row(
                Modifier.padding(top = KitSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (activity != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            activity,
                            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp, lineHeight = 34.sp),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1).sp,
                            color = c.accent,
                            maxLines = 1,
                        )
                        Text("当前活跃", style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        work.activityProgressLabel(),
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 20.sp, lineHeight = 26.sp),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = c.text,
                        maxLines = 1,
                    )
                    Text("活跃度进度", style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("进入摸鱼面板", style = MaterialTheme.typography.labelSmall, color = c.accent, maxLines = 1)
                Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
            }
        }
        WorkProgress(work, Modifier.fillMaxWidth().padding(top = KitSpacing.xs), height = 5.dp, onAdjust = onAdjust)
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
private fun ACommunityStrip(chat: HomeChat, onOpenRoom: () -> Unit, onOpenPrivate: () -> Unit, onOpenMarket: () -> Unit) {
    val c = Kit.colors
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        ACommunityCell(
            icon = KitIcons.Chat,
            label = "聊天室",
            value = when {
                chat.online > 0 -> "${chat.online} 人在线"
                chat.connected -> "已连接"
                else -> "未连接"
            },
            valueColor = if (chat.online > 0 || chat.connected) c.accent else c.muted,
            detail = chat.subtitle().ifBlank { if (chat.connected) "随时来客厅坐坐" else "正在连接聊天室" },
            unread = chat.unread,
            onClick = onOpenRoom,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        ACommunityDivider()
        ACommunityCell(
            icon = KitIcons.ChatBubbleOutline,
            label = "私信",
            value = if (chat.privateUnread > 0) "${chat.privateUnread} 条未读" else "暂无未读",
            valueColor = if (chat.privateUnread > 0) c.accent else c.muted,
            detail = "一对一对话",
            unread = 0,
            onClick = onOpenPrivate,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        ACommunityDivider()
        ACommunityCell(
            icon = KitIcons.Storefront,
            label = "集市",
            value = "去逛逛",
            valueColor = c.accent,
            detail = "积分好物",
            unread = 0,
            onClick = onOpenMarket,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

@Composable
private fun ACommunityDivider() {
    Box(Modifier.fillMaxHeight().width(1.dp).background(Kit.colors.outlineStrong.copy(alpha = 0.45f)))
}

@Composable
private fun ACommunityCell(
    icon: ImageVector,
    label: String,
    value: String,
    valueColor: Color,
    detail: String,
    unread: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Kit.colors
    Column(
        modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c.muted, maxLines = 1)
            if (unread > 0) KitBadge(if (unread > 99) "99+" else unread.toString(), c.accent, filled = true)
        }
        Text(
            value,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp),
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(detail, style = MaterialTheme.typography.labelMedium, color = c.muted, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun HomeDestinations(
    onOpenPosts: () -> Unit,
    onOpenMarket: () -> Unit,
    onOpenHot: () -> Unit,
) {
    val c = Kit.colors
    val items = listOf(
        Triple("帖子", "全部主题", onOpenPosts),
        Triple("集市", "积分好物", onOpenMarket),
        Triple("热帖", "今日热议", onOpenHot),
    )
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
}

@Composable
internal fun ASectionHeader(title: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val c = Kit.colors
    Row(
        modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = action, onClick = onAction),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 20.sp, lineHeight = 26.sp),
            fontWeight = FontWeight.Bold,
            color = c.text,
            maxLines = 1,
        )
        Text(action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = c.accent, maxLines = 1)
        Spacer(Modifier.width(2.dp))
        Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun BSectionHeader(index: String, title: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val c = Kit.colors
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = Kit.sizes.page)
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(Kit.sizes.selector))
                .clickable(role = Role.Button, onClickLabel = action, onClick = onAction),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                index,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = c.accent,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp),
                fontWeight = FontWeight.Bold,
                color = c.text,
                maxLines = 1,
            )
            Text(action, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c.accent, maxLines = 1)
            Spacer(Modifier.width(2.dp))
            Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
        }
        Box(Modifier.fillMaxWidth().padding(top = 2.dp).height(2.dp).background(c.text))
    }
}

@Composable
private fun LatestArticles(state: HomeSnapshot, onOpenHot: () -> Unit, open: (String) -> Unit, compact: Boolean = false, indexed: Boolean = true, centered: Boolean = false) {
    val c = Kit.colors
    if (compact) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BSectionHeader("03", "最新帖子", "查看全部", onOpenHot)
            if (state.loading && state.articles.isEmpty()) {
                Box(Modifier.padding(horizontal = Kit.sizes.page)) { KitSkeletonList(rows = 3, avatar = false) }
            }
            state.error?.let { Box(Modifier.padding(horizontal = Kit.sizes.page)) { KitEmpty("帖子加载失败", it, "重试", state.refresh) } }
            if (!state.loading && state.error == null && state.articles.isEmpty()) {
                Box(Modifier.padding(horizontal = Kit.sizes.page)) { KitEmpty("暂无帖子", actionLabel = "刷新", onAction = state.refresh) }
            }
            if (state.articles.isNotEmpty()) BArticleBoard(state.articles.take(3), onOpenHot, open)
        }
        return
    }
    if (indexed) {
        ALatestArticles(state, onOpenHot, open)
        return
    }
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
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                verticalAlignment = Alignment.Top,
            ) {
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
                        maxLines = 2,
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
private fun ALatestArticles(state: HomeSnapshot, onOpenHot: () -> Unit, open: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        ASectionHeader("最新帖子", "查看全部", onOpenHot)
        when {
            state.loading && state.articles.isEmpty() -> KitSkeletonList(rows = 3, avatar = true)
            state.error != null -> KitEmpty("帖子加载失败", state.error, "重试", state.refresh)
            state.articles.isEmpty() -> KitEmpty("暂无帖子", actionLabel = "刷新", onAction = state.refresh)
            else -> state.articles.take(3).forEachIndexed { index, article ->
                if (index > 0) KitHairline()
                AArticleRow(article, lead = index == 0, onOpen = { open(article.id) })
            }
        }
    }
}

@Composable
private fun AArticleRow(article: HomeArticle, lead: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = Kit.colors
    val name = article.nickname.ifBlank { article.author }
    Row(
        modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClickLabel = "阅读帖子", onClick = onOpen)
            .padding(vertical = if (lead) 12.dp else 11.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        HomeAvatar(name, article.avatar, if (lead) 44.dp else 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (article.sticky || article.perfect) {
                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    if (article.sticky) KitBadge("置顶", c.accent, filled = true)
                    if (article.perfect) KitBadge("优选", c.accent)
                }
            }
            Text(
                article.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = if (lead) 17.sp else 15.sp,
                    lineHeight = if (lead) 24.sp else 21.sp,
                ),
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (article.preview.isNotBlank()) {
                Text(
                    article.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    maxLines = if (lead) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                listOfNotNull(
                    name.takeIf { it.isNotBlank() },
                    "${article.comments} 回复",
                    article.tags.takeIf { it.isNotBlank() }?.let { "#$it" },
                    article.views.takeIf { it > 0 }?.let { "$it 阅" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BArticleBoard(articles: List<HomeArticle>, onOpenHot: () -> Unit, open: (String) -> Unit) {
    val lead = articles.first()
    val rest = articles.drop(1)
    val c = Kit.colors
    Column(Modifier.fillMaxWidth()) {
        BArticleLead(lead, { open(lead.id) })
        if (rest.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                rest.take(2).forEachIndexed { index, article ->
                    if (index > 0) {
                        Box(Modifier.width(1.dp).fillMaxHeight().background(c.outlineStrong.copy(alpha = 0.45f)))
                    }
                    BArticleTile(article, { open(article.id) }, Modifier.weight(1f))
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.outlineStrong.copy(alpha = 0.45f)))
        }
        BMoreAction(onOpenHot)
    }
}

@Composable
private fun BStamp(text: String, ink: Color, accent: Color, filled: Boolean) {
    val shape = RoundedCornerShape(Kit.sizes.selector)
    Box(
        (if (filled) Modifier.background(ink, shape) else Modifier.border(1.dp, ink.copy(alpha = 0.72f), shape))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = if (filled) accent else ink,
            maxLines = 1,
        )
    }
}

@Composable
internal fun HomeAvatar(name: String, avatar: String, size: Dp, modifier: Modifier = Modifier) {
    val c = Kit.colors
    val source = safeWebSource(avatar)
    Box(
        modifier.size(size).clip(RoundedCornerShape(Kit.sizes.selector)).background(c.soft),
        contentAlignment = Alignment.Center,
    ) {
        if (source != null) {
            FeedImage(source, "用户头像", Modifier.fillMaxSize())
        } else {
            Text(
                name.trim().take(1).ifBlank { "?" },
                style = if (size <= 20.dp) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = c.accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BArticleLead(article: HomeArticle, onOpen: () -> Unit) {
    val c = Kit.colors
    val ink = c.primaryText
    val name = article.nickname.ifBlank { article.author }
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth()
                .background(c.accent)
                .clickable(role = Role.Button, onClickLabel = "阅读帖子", onClick = onOpen)
                .padding(horizontal = Kit.sizes.page, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (article.sticky) BStamp("置顶", ink, c.accent, filled = true)
                if (article.perfect) BStamp("优选", ink, c.accent, filled = false)
                Text(
                    article.tags.takeIf { it.isNotBlank() }?.let { "#$it" } ?: "新帖",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5.sp,
                    color = ink.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (article.views > 0) {
                    Text(
                        "${article.views} 阅",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = ink.copy(alpha = 0.66f),
                        maxLines = 1,
                    )
                }
            }
            Text(
                article.title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp, lineHeight = 28.sp),
                fontWeight = FontWeight.Bold,
                color = ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (article.preview.isNotBlank()) {
                Text(
                    article.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = ink.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HomeAvatar(name, article.avatar, 22.dp)
                Text(
                    name,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = ink.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("·", style = MaterialTheme.typography.labelLarge, color = ink.copy(alpha = 0.6f))
                Text(
                    "${article.comments} 回复",
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = ink,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(c.text))
    }
}

@Composable
private fun BArticleTile(article: HomeArticle, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = Kit.colors
    val name = article.nickname.ifBlank { article.author }
    Column(
        modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "阅读帖子", onClick = onOpen)
            .padding(horizontal = Kit.sizes.page, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.height(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (article.sticky || article.perfect) {
                Text(
                    if (article.sticky) "置顶" else "优选",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = c.accent,
                    maxLines = 1,
                )
            }
            Text(
                article.tags.takeIf { it.isNotBlank() }?.let { "#$it" } ?: "",
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
            if (article.views > 0) {
                Text(
                    "${article.views} 阅",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = c.muted,
                    maxLines = 1,
                )
            }
        }
        Text(
            article.title,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 21.sp),
            fontWeight = FontWeight.SemiBold,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.height(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HomeAvatar(name, article.avatar, 16.dp)
            Text(
                name,
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${article.comments} 回复",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = c.accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BMoreAction(onOpenHot: () -> Unit, modifier: Modifier = Modifier) {
    val c = Kit.colors
    Row(
        modifier.fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(c.text)
            .clickable(role = Role.Button, onClickLabel = "查看全部帖子", onClick = onOpenHot)
            .padding(horizontal = Kit.sizes.page),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "全部帖子",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = c.bg,
                maxLines = 1,
            )
            Text(
                "今日热议 · 全部主题",
                style = MaterialTheme.typography.labelSmall,
                color = c.bg.copy(alpha = 0.72f),
                maxLines = 1,
            )
        }
        Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = c.bg, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun WorkHero(work: WorkSnapshot, wide: Boolean, onOpen: () -> Unit, onAdjust: () -> Unit, highlighted: Boolean = true, openLabel: String = "进入摸鱼面板") {
    if (highlighted) HomeFocus(work, wide, onOpen, onAdjust, openLabel) else WorkHeroPlain(work, wide, onOpen, onAdjust)
}

