package dev.fishpi.mobile.compat.routes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.data.HomeWorkSettings
import dev.fishpi.mobile.feature.home.*
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.nav.Destination
import dev.fishpi.mobile.ui.shell.AppWidth
import dev.fishpi.mobile.ui.shell.WorkHero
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
    val draft = s.workSettingsDraft
    val edit = { controller.dispatch(HomeAction.OpenWorkSettings) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        KitTopBar("摸鱼面板", onBack)
        LazyColumn(contentPadding = PaddingValues(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.section)) {
            item("work") { WorkHero(snap.work, wide, edit, edit) }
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
                    Text("今日活跃", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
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
                        KitTextAction("活跃度说明", { onOpenArticle(HomeLivenessHelpArticleId) }, compact = true)
                    }
                }
            }
            item("quote") {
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
            item("milestones") {
                KitActionRow(KitIcons.History, "社区大事记", "浏览社区里程碑与历史记录", { onNavigate(Destination.Milestones) }, showDivider = false)
            }
            item("hot") { Text("最新帖子", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted) }
            items(s.recommendedArticles, key = { "article:${it.id}" }) { post ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "阅读帖子", onClick = { onOpenArticle(post.id) })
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
