package dev.fishpi.mobile.compat.routes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.feature.home.formatLivenessValue
import dev.fishpi.mobile.feature.home.HomeAction
import dev.fishpi.mobile.feature.home.HomeController
import dev.fishpi.mobile.feature.home.model.homeTimeMinutes
import dev.fishpi.mobile.ui.shell.HomeArticle
import dev.fishpi.mobile.ui.shell.HomeSnapshot
import dev.fishpi.mobile.ui.shell.WorkSnapshot
import java.time.LocalDateTime
import kotlinx.coroutines.delay

@Composable
internal fun LegacyHomeSnapshot(
    controller: HomeController,
    active: Boolean,
): HomeSnapshot {
    val state by controller.state.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(active) {
        if (active) while (true) {
            now = LocalDateTime.now()
            delay(30_000)
        }
    }
    val settings = state.workSettings
    val start = homeTimeMinutes(settings.startTime)
    val end = homeTimeMinutes(settings.endTime)
    val minute = now.hour * 60 + now.minute
    val resting = now.dayOfWeek.value in settings.restDays()
    val progress = if (resting || end <= start) null else ((minute - start).toFloat() / (end - start)).coerceIn(0f, 1f)
    val remaining = (end - minute).coerceAtLeast(0)
    val status = when {
        resting -> "今天休息"
        minute < start -> "尚未上班"
        minute >= end -> "今日已下班"
        remaining >= 60 -> "距下班 ${remaining / 60} 小时 ${remaining % 60} 分钟"
        else -> "距下班 $remaining 分钟"
    }
    val greeting = when (now.hour) {
        in 5..10 -> "早上好"
        in 11..13 -> "中午好"
        in 14..17 -> "下午好"
        else -> "晚上好"
    }
    val day = "${now.monthValue} 月 ${now.dayOfMonth} 日 · 星期${"一二三四五六日"[now.dayOfWeek.value - 1]}"
    val liveness = state.activity?.liveness?.takeIf { it.isFinite() && it >= 0 }
    return HomeSnapshot(
        work = WorkSnapshot(
            greeting = state.displayName.takeIf(String::isNotBlank)?.let { "$greeting，$it" } ?: greeting,
            day = day,
            status = status,
            hours = "${settings.startTime}–${settings.endTime}",
            progress = progress,
            activity = liveness?.let { formatLivenessValue(it) },
            resting = resting,
            activityValue = liveness?.toFloat(),
        ),
        articles = state.recommendedArticles.take(3).map {
            HomeArticle(
                it.id, it.title, it.author, it.tags, it.commentCount, it.sticky, it.perfect,
                nickname = it.nickname, avatar = it.avatar, preview = it.preview, views = it.views,
            )
        },
        hotComments = state.hotComments,
        dispatch = controller::dispatch,
        loading = state.isLoadingRecommended,
        error = state.recommendedError,
        refresh = { controller.dispatch(HomeAction.LoadRecommended(refresh = true)) },
    )
}
