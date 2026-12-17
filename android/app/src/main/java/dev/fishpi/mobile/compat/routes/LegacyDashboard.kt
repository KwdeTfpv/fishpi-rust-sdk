package dev.fishpi.mobile.compat.routes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.data.HomeWorkSettings
import dev.fishpi.mobile.feature.home.*
import dev.fishpi.mobile.feature.home.model.HomeArticleUiModel
import dev.fishpi.mobile.feature.home.model.HomeHotCommentUiModel
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.nav.Destination
import dev.fishpi.mobile.ui.shell.ASectionHeader
import dev.fishpi.mobile.ui.shell.AppWidth
import dev.fishpi.mobile.ui.shell.HomeAvatar
import dev.fishpi.mobile.ui.shell.BSectionHeader
import dev.fishpi.mobile.ui.shell.HomeLayout
import dev.fishpi.mobile.ui.shell.HomeSnapshot
import dev.fishpi.mobile.ui.shell.LocalHomeLayout
import dev.fishpi.mobile.ui.shell.WorkHero
import dev.fishpi.mobile.ui.shell.WorkSnapshot
import dev.fishpi.mobile.ui.shell.rememberAppWidth

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DashboardRoute(
    controller: HomeController,
    active: Boolean,
    onBack: () -> Unit,
    onNavigate: (Destination) -> Unit,
    onOpenArticle: (String) -> Unit,
) {
    val s by controller.state.collectAsStateWithLifecycle()
    val snap = LegacyHomeSnapshot(controller, active)
    val wide = rememberAppWidth() != AppWidth.Compact
    val layout = LocalHomeLayout.current
    val draft = s.workSettingsDraft
    val edit = { controller.dispatch(HomeAction.OpenWorkSettings) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        KitTopBar("摸鱼面板", onBack)
        if (layout == HomeLayout.B) {
            BDashboard(s, snap, edit, onNavigate, onOpenArticle, controller)
        } else LazyColumn(
            contentPadding = PaddingValues(Kit.sizes.page),
            verticalArrangement = Arrangement.spacedBy(if (layout == HomeLayout.A) 20.dp else Kit.sizes.section),
        ) {
            item("work") { WorkHero(snap.work, wide, edit, edit, highlighted = layout == HomeLayout.A, openLabel = "调整工作时间") }
            item("hours") {
                KitActionRow(
                    KitIcons.Clock,
                    "工作时间与休息日",
                    "${s.workSettings.startTime}–${s.workSettings.endTime} · ${restLabel(s.workSettings)}",
                    edit,
                    showDivider = false,
                )
            }
            item("activity") {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    if (layout == HomeLayout.A) {
                        ASectionHeader("今日活跃", "说明", { onOpenArticle(HomeLivenessHelpArticleId) })
                    } else {
                        Text("今日活跃", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                    }
                    StatusLine("签到", when (s.activity?.checkedIn) { true -> "已签到"; false -> "未签到"; null -> "状态待更新" })
                    snap.work.activity?.let { StatusLine("活跃度", it) }
                    val claimed = s.livenessRewarded == true
                    KitActionRow(
                        KitIcons.CardGiftcard,
                        "昨日活跃奖励",
                        when {
                            claimed -> "已领取"
                            s.isRewarding -> "领取中"
                            else -> "可领取"
                        },
                        { controller.dispatch(HomeAction.ClaimYesterdayLivenessReward) },
                        enabled = !s.isRewarding && !claimed,
                        showDivider = false,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                        KitTextAction("更新状态", { controller.dispatch(HomeAction.RefreshActivity) }, compact = true)
                        if (layout != HomeLayout.A) {
                            KitTextAction("活跃度说明", { onOpenArticle(HomeLivenessHelpArticleId) }, compact = true)
                        }
                    }
                }
            }
            item("quote") {
                if (layout == HomeLayout.A) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        ASectionHeader("社区热评", "换一条", { controller.dispatch(HomeAction.LoadHotComment(advance = true)) })
                        AHotCommentBody(s, onOpenArticle, controller)
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        Text("每日一句", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                        s.quoteText.takeIf(String::isNotBlank)?.let { quote ->
                            Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                                Text("“", style = MaterialTheme.typography.headlineSmall, color = Kit.colors.accent)
                                Text(quote, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        KitTextAction("换一句", { controller.dispatch(HomeAction.LoadQuote) }, compact = true)
                    }
                }
            }
            item("milestones") {
                KitActionRow(KitIcons.History, "社区大事记", "浏览社区里程碑与历史记录", { onNavigate(Destination.Milestones) }, showDivider = false)
            }
            item("hot") {
                if (layout == HomeLayout.A) {
                    ASectionHeader("最新帖子", "全部", { onNavigate(Destination.Articles) })
                } else {
                    Text("最新帖子", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                }
            }
            itemsIndexed(s.recommendedArticles, key = { _, post -> "article:${post.id}" }) { index, post ->
                if (layout == HomeLayout.A) {
                    if (index > 0) KitHairline()
                    APanelArticleRow(post, { onOpenArticle(post.id) })
                } else {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button, onClickLabel = "阅读帖子", onClick = { onOpenArticle(post.id) })
                            .padding(vertical = KitSpacing.xs),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(post.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(post.author, post.time, "${post.commentCount} 回复").filter(String::isNotBlank).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = Kit.colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            item("page") {
                when {
                    s.isLoadingRecommended -> KitSkeletonList(rows = 3, avatar = false)
                    s.recommendedError != null -> KitEmpty("推荐暂时无法加载", s.recommendedError, "重试") { controller.dispatch(if (s.recommendedArticles.isEmpty()) HomeAction.LoadRecommended(true) else HomeAction.LoadMoreRecommended) }
                    s.recommendedArticles.isEmpty() -> KitEmpty("暂无推荐", actionLabel = "刷新") { controller.dispatch(HomeAction.LoadRecommended(true)) }
                    s.recommendedHasMore -> KitTextAction("继续加载", { controller.dispatch(HomeAction.LoadMoreRecommended) }, compact = true)
                    else -> Text("已到末尾", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                }
            }
        }
    }
    if (s.showWorkSettingsDialog) {
        KitDialog(
            onDismissRequest = { controller.dispatch(HomeAction.DismissWorkSettings) },
            title = "工作时间与休息日",
            dismissLabel = "取消",
            confirmLabel = "应用",
            confirmEnabled = draft.isValid,
            onConfirm = { controller.dispatch(HomeAction.SaveWorkSettings) },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitTextField(draft.startTime, { controller.dispatch(HomeAction.ChangeWorkStartTime(it)) }, Modifier.weight(1f), label = "上班 HH:mm", singleLine = true)
                KitTextField(draft.endTime, { controller.dispatch(HomeAction.ChangeWorkEndTime(it)) }, Modifier.weight(1f), label = "下班 HH:mm", singleLine = true)
            }
            if (!draft.isValid) Text("请输入有效的起止时间，下班须晚于上班。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.danger)
            Text("休息日", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                listOf("双休" to HomeWorkSettings.WEEKEND_DOUBLE, "单休" to HomeWorkSettings.WEEKEND_SINGLE, "自定义" to HomeWorkSettings.WEEKEND_CUSTOM).forEach { (label, key) ->
                    KitChip(label, draft.weekendMode == key, { controller.dispatch(HomeAction.ChangeWeekendMode(key)) })
                }
            }
            if (draft.weekendMode == HomeWorkSettings.WEEKEND_CUSTOM) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    "一二三四五六日".forEachIndexed { i, day ->
                        KitChip("周$day", i + 1 in draft.customRestDays, { controller.dispatch(HomeAction.ToggleCustomRestDay(i + 1)) })
                    }
                }
            }
        }
    }
}

@Composable
private fun BDashboard(
    s: HomeState,
    snap: HomeSnapshot,
    edit: () -> Unit,
    onNavigate: (Destination) -> Unit,
    onOpenArticle: (String) -> Unit,
    controller: HomeController,
) {
    val c = Kit.colors
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Kit.sizes.page),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item("hero") {
            Column(Modifier.fillMaxWidth()) {
                BWorkBlock(snap.work, edit)
                BShortcutRow(s, edit, onNavigate)
            }
        }
        item("activity") {
            Column(Modifier.fillMaxWidth()) {
                BSectionHeader("01", "今日活跃", "说明", { onOpenArticle(HomeLivenessHelpArticleId) })
                BActivityBody(s, snap.work.activity, controller)
            }
        }
        item("hotComment") {
            Column(Modifier.fillMaxWidth()) {
                BSectionHeader("02", "社区热评", "换一条", { controller.dispatch(HomeAction.LoadHotComment(advance = true)) })
                BHotCommentBody(s, onOpenArticle, controller)
            }
        }
        item("hot") {
            Column(Modifier.fillMaxWidth()) {
                BSectionHeader("03", "最新帖子", "全部", { onNavigate(Destination.Articles) })
                when {
                    s.isLoadingRecommended && s.recommendedArticles.isEmpty() -> Box(Modifier.padding(horizontal = Kit.sizes.page)) {
                        KitSkeletonList(rows = 3, avatar = false)
                    }
                    s.recommendedError != null && s.recommendedArticles.isEmpty() -> Box(Modifier.padding(horizontal = Kit.sizes.page)) {
                        KitEmpty("推荐暂时无法加载", s.recommendedError, "重试") {
                            controller.dispatch(HomeAction.LoadRecommended(true))
                        }
                    }
                    s.recommendedArticles.isEmpty() -> Box(Modifier.padding(horizontal = Kit.sizes.page)) {
                        KitEmpty("暂无推荐", actionLabel = "刷新") {
                            controller.dispatch(HomeAction.LoadRecommended(true))
                        }
                    }
                    else -> {
                        val rows = s.recommendedArticles.chunked(2)
                        rows.forEachIndexed { rowIndex, row ->
                            if (rowIndex > 0) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(c.outlineStrong.copy(alpha = 0.45f)))
                            }
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                                row.forEachIndexed { column, post ->
                                    if (column > 0) {
                                        Box(Modifier.width(1.dp).fillMaxHeight().background(c.outlineStrong.copy(alpha = 0.45f)))
                                    }
                                    BPostTile(post, { onOpenArticle(post.id) }, Modifier.weight(1f))
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.outlineStrong.copy(alpha = 0.45f)))
                    }
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page).padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    s.recommendedError?.takeIf { s.recommendedArticles.isNotEmpty() }?.let { message ->
                        Text("加载失败：$message", style = MaterialTheme.typography.bodySmall, color = c.danger)
                    }
                    when {
                        s.recommendedArticles.isEmpty() -> Unit
                        s.isLoadingRecommendedMore -> Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
                            Text("正在加载", style = MaterialTheme.typography.labelMedium, color = c.muted)
                        }
                        s.recommendedHasMore -> KitButton(
                            label = "继续加载",
                            onClick = { controller.dispatch(HomeAction.LoadMoreRecommended) },
                            modifier = Modifier.fillMaxWidth(),
                            prominent = false,
                        )
                        else -> Text(
                            "已到末尾",
                            Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelSmall,
                            color = c.muted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BWorkBlock(work: WorkSnapshot, onAdjust: () -> Unit) {
    val c = Kit.colors
    val ink = c.primaryText
    val shape = RoundedCornerShape(Kit.sizes.selector)
    val fraction = ((work.activityValue ?: 0f) / 100f).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth()
                .background(c.accent)
                .clickable(role = Role.Button, onClickLabel = "调整摸鱼时间", onClick = onAdjust)
                .padding(horizontal = Kit.sizes.page, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("今日摸鱼", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Text(
                    work.day,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    color = ink.copy(alpha = 0.8f),
                    maxLines = 1,
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(
                        work.activity ?: "—",
                        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 48.sp, lineHeight = 52.sp),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.5).sp,
                        color = ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("当前活跃", style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.78f), maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        work.activity?.let { "$it / 100" } ?: "—",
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
                Modifier.fillMaxWidth()
                    .height(6.dp)
                    .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }
                    .background(ink.copy(alpha = 0.22f), shape),
            ) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(ink, shape))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.22f)))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    work.hours,
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = ink,
                    maxLines = 1,
                )
                Text("·", style = MaterialTheme.typography.labelLarge, color = ink.copy(alpha = 0.6f))
                Text(
                    work.status,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = ink.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = ink.copy(alpha = 0.8f), modifier = Modifier.size(16.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(c.text))
    }
}

@Composable
private fun BShortcutRow(s: HomeState, edit: () -> Unit, onNavigate: (Destination) -> Unit) {
    val c = Kit.colors
    Column(Modifier.fillMaxWidth().background(c.surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.outlineStrong.copy(alpha = 0.5f)))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            BShortcut(
                KitIcons.Clock,
                "工作时间",
                "${s.workSettings.startTime}–${s.workSettings.endTime} · ${restLabel(s.workSettings)}",
                edit,
                Modifier.weight(1f),
            )
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.outlineStrong.copy(alpha = 0.32f)))
            BShortcut(
                KitIcons.History,
                "社区大事记",
                "里程碑与历史记录",
                { onNavigate(Destination.Milestones) },
                Modifier.weight(1f),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.outlineStrong.copy(alpha = 0.5f)))
    }
}

@Composable
private fun BShortcut(icon: ImageVector, title: String, detail: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Kit.colors
    Row(
        modifier.fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Kit.sizes.page, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BActivityBody(s: HomeState, activity: String?, controller: HomeController) {
    val c = Kit.colors
    val shape = RoundedCornerShape(Kit.sizes.selector)
    val claimed = s.livenessRewarded == true
    val check = s.activity?.checkedIn
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    activity ?: "—",
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 48.sp, lineHeight = 52.sp),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.5).sp,
                    color = if (activity != null) c.accent else c.muted,
                    maxLines = 1,
                )
                Text("活跃度", style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    when (check) {
                        true -> "已签到"
                        false -> "未签到"
                        null -> "待更新"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (check == true) c.accent else c.muted,
                    maxLines = 1,
                )
                Text("今日签到", style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.outlineStrong.copy(alpha = 0.35f)))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(KitIcons.CardGiftcard, contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("昨日活跃奖励", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1)
                Text(
                    when {
                        claimed -> "已领取"
                        s.isRewarding -> "领取中"
                        else -> "可领取"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (claimed) c.muted else c.accent,
                    maxLines = 1,
                )
            }
            when {
                claimed -> Text(
                    "已领取",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = c.muted,
                    maxLines = 1,
                )
                s.isRewarding -> Text(
                    "领取中",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = c.muted,
                    maxLines = 1,
                )
                else -> Box(
                    Modifier.clip(shape)
                        .background(c.accent)
                        .clickable(role = Role.Button, onClickLabel = "领取昨日活跃奖励") {
                            controller.dispatch(HomeAction.ClaimYesterdayLivenessReward)
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        "领取",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        color = c.primaryText,
                        maxLines = 1,
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            KitTextAction("更新状态", { controller.dispatch(HomeAction.RefreshActivity) }, compact = true)
        }
    }
}

@Composable
private fun BHotCommentBody(s: HomeState, onOpenArticle: (String) -> Unit, controller: HomeController) {
    val c = Kit.colors
    LaunchedEffect(Unit) {
        if (s.hotComments.isEmpty() && !s.isLoadingHotComment && s.hotCommentError == null) {
            controller.dispatch(HomeAction.LoadHotComment())
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            s.isLoadingHotComment && s.hotComments.isEmpty() -> Text("正在整理热评", style = MaterialTheme.typography.bodySmall, color = c.muted)
            s.hotCommentError != null && s.hotComments.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "热评暂时无法加载",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                KitTextAction("重试", { controller.dispatch(HomeAction.LoadHotComment(advance = true)) }, compact = true)
            }
            s.hotComments.isEmpty() -> Text("暂时没有热评", style = MaterialTheme.typography.bodySmall, color = c.muted)
            else -> BHotCommentRow(s.hotComments[s.hotCommentIndex.coerceIn(0, s.hotComments.lastIndex)], onOpenArticle)
        }
        s.hotCommentError?.takeIf { s.hotComments.isNotEmpty() }?.let { message ->
            Text("加载失败：$message", style = MaterialTheme.typography.bodySmall, color = c.danger)
        }
    }
}

@Composable
private fun AHotCommentBody(s: HomeState, onOpenArticle: (String) -> Unit, controller: HomeController) {
    val c = Kit.colors
    LaunchedEffect(Unit) {
        if (s.hotComments.isEmpty() && !s.isLoadingHotComment && s.hotCommentError == null) {
            controller.dispatch(HomeAction.LoadHotComment())
        }
    }
    when {
        s.isLoadingHotComment && s.hotComments.isEmpty() -> Text("正在整理热评…", style = MaterialTheme.typography.bodySmall, color = c.muted)
        s.hotCommentError != null && s.hotComments.isEmpty() -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "热评暂时无法加载",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            KitTextAction("重试", { controller.dispatch(HomeAction.LoadHotComment(advance = true)) }, compact = true)
        }
        s.hotComments.isEmpty() -> Text("暂时没有热评", style = MaterialTheme.typography.bodySmall, color = c.muted)
        else -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            AHotCommentRow(s.hotComments[s.hotCommentIndex.coerceIn(0, s.hotComments.lastIndex)], onOpenArticle)
            s.hotCommentError?.let { message ->
                Text("加载失败：$message", style = MaterialTheme.typography.bodySmall, color = c.danger)
            }
        }
    }
}

@Composable
private fun AHotCommentRow(comment: HomeHotCommentUiModel, onOpenArticle: (String) -> Unit) {
    val c = Kit.colors
    val name = comment.nickname.ifBlank { comment.author }
    Column(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "查看原帖", onClick = { onOpenArticle(comment.articleId) }),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeAvatar(name, comment.avatar, 38.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(comment.time, style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
            }
            if (comment.upCount > 0) KitBadge("${comment.upCount} 赞", c.accent)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(3.dp).heightIn(min = 44.dp).background(c.accent, RoundedCornerShape(1.dp)))
            Text(
                comment.content,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 26.sp),
                fontWeight = FontWeight.Medium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "来自《${comment.articleTitle}》",
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun APanelArticleRow(post: HomeArticleUiModel, onOpen: () -> Unit) {
    val c = Kit.colors
    val name = post.nickname.ifBlank { post.author }
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClickLabel = "阅读帖子", onClick = onOpen)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        HomeAvatar(name, post.avatar, 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (post.sticky || post.perfect) {
                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    if (post.sticky) KitBadge("置顶", c.accent, filled = true)
                    if (post.perfect) KitBadge("优选", c.accent)
                }
            }
            Text(
                post.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 21.sp),
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (post.preview.isNotBlank()) {
                Text(
                    post.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                listOfNotNull(
                    name.takeIf { it.isNotBlank() },
                    "${post.commentCount} 回复",
                    post.time.takeIf { it.isNotBlank() },
                    post.tags.takeIf { it.isNotBlank() }?.let { "#$it" },
                    post.views.takeIf { it > 0 }?.let { "$it 阅" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BHotCommentRow(comment: HomeHotCommentUiModel, onOpenArticle: (String) -> Unit) {
    val c = Kit.colors
    val name = comment.nickname.ifBlank { comment.author }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(Kit.sizes.selector))
            .clickable(role = Role.Button, onClickLabel = "查看原帖", onClick = { onOpenArticle(comment.articleId) }),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeAvatar(name, comment.avatar, 36.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    comment.time,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = c.muted,
                    maxLines = 1,
                )
            }
            if (comment.upCount > 0) {
                Text(
                    "${comment.upCount} 赞",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = c.accent,
                    maxLines = 1,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(3.dp).heightIn(min = 44.dp).background(c.accent, RoundedCornerShape(Kit.sizes.selector)))
            Text(
                comment.content,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 26.sp),
                fontWeight = FontWeight.Medium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "来自《${comment.articleTitle}》",
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun BPostTile(post: HomeArticleUiModel, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = Kit.colors
    val name = post.nickname.ifBlank { post.author }
    Column(
        modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "阅读帖子", onClick = onOpen)
            .padding(horizontal = Kit.sizes.page, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.height(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (post.sticky || post.perfect) {
                Text(
                    if (post.sticky) "置顶" else "优选",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = c.accent,
                    maxLines = 1,
                )
            }
            Text(
                post.tags.takeIf { it.isNotBlank() }?.let { "#$it" } ?: "",
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
            if (post.views > 0) {
                Text(
                    "${post.views} 阅",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = c.muted,
                    maxLines = 1,
                )
            }
        }
        Text(
            post.title,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 21.sp),
            fontWeight = FontWeight.SemiBold,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.height(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HomeAvatar(name, post.avatar, 16.dp)
            Text(
                name,
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${post.commentCount} 回复",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = c.accent,
                maxLines = 1,
            )
        }
    }
}

private fun restLabel(settings: HomeWorkSettings): String {
    val days = settings.restDays().sorted()
    return when (days) {
        listOf(6, 7) -> "双休"
        listOf(7) -> "单休"
        emptyList<Int>() -> "无固定休息日"
        else -> days.joinToString("、") { "周${"一二三四五六日"[it - 1]}" }
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
        Spacer(Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
