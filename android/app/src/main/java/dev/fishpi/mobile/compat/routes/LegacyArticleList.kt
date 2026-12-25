package dev.fishpi.mobile.compat.routes

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.domain.article.ArticleFeed
import dev.fishpi.mobile.domain.article.ArticleLinkSummaries
import dev.fishpi.mobile.ui.article.LocalArticleLinkSummaries
import dev.fishpi.mobile.ui.article.ArticleWriterPage
import dev.fishpi.mobile.domain.article.ArticleWriter
import dev.fishpi.mobile.compat.article.ArticleReadersHost
import dev.fishpi.mobile.ui.posts.PostDraft
import dev.fishpi.mobile.ui.posts.PostSummary
import dev.fishpi.mobile.ui.posts.PostsDrafts
import dev.fishpi.mobile.ui.posts.PostsFilter
import dev.fishpi.mobile.ui.posts.PostsListStatus
import dev.fishpi.mobile.ui.posts.PostsState
import dev.fishpi.mobile.ui.posts.PostsPage
import dev.fishpi.mobile.ui.shell.HomeLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

private class LegacyArticleListControllers(
    val article: ArticleFeed,
    val publish: ArticleWriter,
) {
    var initialized = false
}

private val LocalLegacyArticleList = staticCompositionLocalOf<LegacyArticleListControllers> {
    error("LegacyArticleListHost is required")
}

@Composable
internal fun LegacyArticleListHost(session: AppSession, refreshActivity: () -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val articleScope = remember(session.handle, session.user.userId) { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    val summaries = remember(articleScope) { ArticleLinkSummaries() }
    val controllers = remember(articleScope) {
        LegacyArticleListControllers(
            article = ArticleFeed(session.handle, articleScope, summaries),
            publish = ArticleWriter(context.applicationContext, session.handle, session.user.userId, refreshActivity),
        )
    }
    DisposableEffect(controllers) {
        onDispose {
            controllers.publish.close()
            articleScope.cancel()
        }
    }
    CompositionLocalProvider(LocalLegacyArticleList provides controllers, LocalArticleLinkSummaries provides summaries) {
        ArticleReadersHost(session, refreshActivity, content)
    }
}

@Composable
internal fun legacySelectRecentArticles(): () -> Unit {
    val controllers = LocalLegacyArticleList.current
    return remember(controllers) {
        {
            controllers.initialized = true
            controllers.article.selectRecent()
        }
    }
}

@Composable
internal fun LegacyArticleList(
    active: Boolean,
    onOpenArticle: (String, String?) -> Unit,
    onRootChromeVisible: (Boolean) -> Unit,
    onNotice: () -> Unit,
    layout: HomeLayout,
    noticeUnread: Long,
) {
    val controllers = LocalLegacyArticleList.current
    val controller = controllers.article
    val publishController = controllers.publish
    val state = controller.state
    val openArticle by rememberUpdatedState(onOpenArticle)
    val chromeVisible by rememberUpdatedState(onRootChromeVisible)
    val listState = rememberLazyGridState()
    var draftsOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(controllers) {
        if (!controllers.initialized) {
            controllers.initialized = true
            controller.refresh()
        }
    }
    LaunchedEffect(active, publishController.notice) {
        if (active) publishController.notice?.let { FishPiNotifier.success(it); publishController.notice = null }
    }
    LaunchedEffect(active, publishController.published) {
        if (active) publishController.published?.let { id ->
            publishController.newForm()
            controller.showWriter(false)
            controller.refresh()
            openArticle(id, null)
        }
    }
    DisposableEffect(controllers) {
        onDispose { chromeVisible(true) }
    }
    SideEffect { if (active) chromeVisible(!state.publishOpen) }

    if (state.publishOpen) {
        key(publishController.instance) {
            ArticleWriterPage(publishController, active) {
                val verify = publishController.submittedWithoutId && !publishController.needsDraftCheck
                if (publishController.needsDraftCheck) draftsOpen = true
                publishController.newForm()
                controller.showWriter(false)
                if (verify) controller.refresh()
            }
        }
    } else {
        PostsPage(
            state = PostsState(
                articles = remember(state.rawArticles) {
                    state.rawArticles.map {
                        PostSummary(it.id, it.title, it.preview, it.author, it.avatar, it.time, it.tags.joinToString(","),
                            it.comments, it.views, it.sticky == true, it.perfect == true)
                    }
                },
                filter = PostsFilter(state.filter.key, state.filter.label),
                availableFilters = state.availableFilters.map { PostsFilter(it.key, it.label) },
                tagInput = state.tagInput,
                appliedTag = state.appliedTag,
                list = PostsListStatus(state.loading, state.loadingMore, state.rawArticles.isEmpty(), state.hasMore && !state.loading && !state.loadingMore, state.error),
            ),
            listState = listState,
            layout = layout,
            active = active,
            noticeUnread = noticeUnread,
            onNotice = onNotice,
            onDrafts = { draftsOpen = true },
            onWrite = {
                publishController.open("")
                controller.showWriter(true)
            },
            onRefresh = controller::refresh,
            onLoadMore = controller::loadMore,
            onChangeFilter = controller::selectFilter,
            onChangeTagInput = controller::editTag,
            onApplyTag = controller::applyTag,
            onOpenPost = { id -> state.rawArticles.firstOrNull { it.id == id }?.let { openArticle(it.id, it.title) } },
        )
        if (active && draftsOpen) {
            LaunchedEffect(publishController) {
                publishController.listDrafts()
            }
            PostsDrafts(
                drafts = publishController.drafts.map { draft ->
                    PostDraft(draft.id, draft.title, listOfNotNull(draft.time.takeIf(String::isNotBlank), draft.summary.takeIf(String::isNotBlank)).joinToString(" · "), draft.tags)
                },
                loading = publishController.loadingDrafts,
                error = publishController.draftsError,
                onDismiss = { draftsOpen = false },
                more = publishController.draftsMore,
                onMore = { publishController.listDrafts(true) },
                onRetry = publishController::retryDrafts,
                onOpen = { draftId ->
                    draftsOpen = false
                    controller.showWriter(true)
                    publishController.open(draftId)
                },
                onDelete = publishController::delete,
            )
        }
    }
}

