package dev.fishpi.mobile.feature.home

import dev.fishpi.mobile.data.HomeFeedAccount
import dev.fishpi.mobile.data.homeFeedError
import dev.fishpi.mobile.feature.home.mapper.toHomeHotCommentUiModel
import dev.fishpi.mobile.feature.home.model.HomeHotCommentUiModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class HotComments(
    val rows: List<HomeHotCommentUiModel> = emptyList(),
    val preview: HomeHotCommentUiModel? = null,
    val nextPage: Int = 1,
    val hasMore: Boolean = true,
    val loading: Boolean = false,
    val error: String? = null,
    val retryRefresh: Boolean = false,
    val partial: Boolean = false,
    val skippedEmptyPages: Boolean = false,
    val revision: Int = 0,
) {
    val nextPreview get() = rows.getOrNull(rows.indexOfFirst { it.commentId == preview?.commentId } + 1)
    val canAdvance get() = nextPreview != null || hasMore
}

internal class HotCommentShelf(
    private val api: HomeFeedAccount,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<HomeState>,
) {
    private val current get() = state.value.hotComments
    private fun publish(value: HotComments) = state.update { it.copy(hotComments = value) }

    fun show() {
        if (current.nextPage == 1 && current.error == null) refresh()
    }

    fun refresh() = fetch(reset = true, advance = false)

    fun more() {
        if (current.hasMore) fetch(reset = false, advance = false)
    }

    fun next() {
        val old = current
        if (old.loading) return
        val next = old.nextPreview
        if (next != null) publish(old.copy(preview = next))
        else fetch(reset = !old.hasMore, advance = true)
    }

    private fun fetch(reset: Boolean, advance: Boolean) {
        val old = current
        if (old.loading) return
        publish(old.copy(loading = true, error = null, retryRefresh = reset))
        scope.launch {
            try {
                val base = if (reset) HotComments() else old
                val seen = base.rows.mapTo(hashSetOf()) { it.commentId }
                val previous = old.preview
                if (!reset && previous != null) seen.add(previous.commentId)
                var page = base.nextPage
                var more: Boolean
                var partial = false
                val candidates = mutableListOf<HomeHotCommentUiModel>()
                var nextError: String? = null
                do {
                    val result = try {
                        api.hotComments(page)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (candidates.isEmpty()) throw e
                        nextError = homeFeedError(e, "下一页热评未能加载")
                        more = true
                        break
                    }
                    page = result.page + 1
                    more = result.hasMore
                    partial = partial || result.partial
                    result.rows.filter { seen.add(it.commentId) }.mapTo(candidates) { it.toHomeHotCommentUiModel() }
                } while (more && candidates.size < MinimumPicks && page - base.nextPage < 2)
                val picks = rank(candidates, base.rows.lastOrNull() ?: previous)
                val rows = if (reset && !advance && previous != null) {
                    picks.sortedByDescending { it.commentId == previous.commentId }
                } else (base.rows + picks).takeLast(HistoryLimit)
                val preview = when {
                    previous == null -> rows.firstOrNull()
                    advance -> picks.firstOrNull { it.commentId != previous.commentId } ?: previous
                    else -> rows.firstOrNull { it.commentId == previous.commentId } ?: previous
                }
                publish(HotComments(
                    rows = rows,
                    preview = preview,
                    nextPage = page,
                    hasMore = more,
                    partial = partial,
                    error = nextError,
                    skippedEmptyPages = candidates.isEmpty() && more,
                    revision = if (reset) old.revision + 1 else old.revision,
                ))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                publish(old.copy(error = homeFeedError(e, "热评暂时无法加载"), retryRefresh = reset))
            }
        }
    }

    private fun rank(rows: List<HomeHotCommentUiModel>, previous: HomeHotCommentUiModel?): List<HomeHotCommentUiModel> {
        val remaining = rows.sortedWith(compareBy<HomeHotCommentUiModel> { it.commentId == previous?.commentId }
            .thenByDescending { it.upCount }).toMutableList()
        return buildList<HomeHotCommentUiModel> {
            var lastArticle = previous?.articleId
            while (remaining.isNotEmpty()) {
                val index = remaining.indexOfFirst { it.articleId != lastArticle }
                val row = remaining.removeAt(index.coerceAtLeast(0))
                add(row)
                lastArticle = row.articleId
            }
        }
    }

    private companion object {
        const val MinimumPicks = 3
        const val HistoryLimit = 240
    }
}
