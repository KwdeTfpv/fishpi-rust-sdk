package dev.fishpi.mobile.domain.article

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.fishpi.mobile.data.ArticlePages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class ArticleRow(
    val id: String,
    val title: String,
    val preview: String,
    val author: String,
    val avatar: String,
    val time: String,
    val tags: List<String>,
    val comments: Long,
    val views: Long,
    val sticky: Boolean?,
    val perfect: Boolean?,
)

internal data class ArticleFilter(val key: String, val label: String)

private val baseFilters = listOf(ArticleFilter("recent", "最新"), ArticleFilter("hot", "热门"), ArticleFilter("good", "点赞"), ArticleFilter("reply", "回复"))
private val recentFilters = baseFilters + ArticleFilter("long", "长篇")
private val taggedFilters = baseFilters + ArticleFilter("perfect", "优选")

internal data class ArticleFeedState(
    val rawArticles: List<ArticleRow> = emptyList(),
    val filter: ArticleFilter = recentFilters.first(),
    val availableFilters: List<ArticleFilter> = recentFilters,
    val tagInput: String = "",
    val appliedTag: String = "",
    val appliedTagId: String = "",
    val nextPage: Int = 1,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val error: String? = null,
    val publishOpen: Boolean = false,
)

internal class ArticleFeed(
    private val owner: Long,
    private val scope: CoroutineScope,
    private val summaries: ArticleLinkSummaries,
) {
    var state by mutableStateOf(ArticleFeedState())
        private set
    private var job: Job? = null
    private var tagJob: Job? = null
    private val tagIds = mutableMapOf<String, String>()

    fun showWriter(open: Boolean) { state = state.copy(publishOpen = open) }
    fun editTag(value: String) { state = state.copy(tagInput = value) }
    fun selectFilter(key: String) = select(key, state.appliedTag, state.appliedTagId)
    fun applyTag(value: String) {
        val label = value.trim()
        if (label.isEmpty()) {
            select(state.filter.key, "", "")
            return
        }
        if (label.all(Char::isDigit)) {
            select(state.filter.key, label, label)
            return
        }
        tagIds[label.lowercase()]?.let { select(state.filter.key, label, it); return }
        resolveTag(label)
    }
    fun selectRecent() = select("recent", "", "")

    private fun select(key: String, tag: String, tagId: String) {
        tagJob?.cancel()
        val choices = if (tag.isBlank()) recentFilters else taggedFilters
        val filter = choices.firstOrNull { it.key == key } ?: choices.first()
        if (state.filter == filter && state.appliedTag == tag && state.appliedTagId == tagId && (state.loading || state.rawArticles.isNotEmpty())) {
            if (state.tagInput != tag) state = state.copy(tagInput = tag)
            return
        }
        state = state.copy(rawArticles = emptyList(), filter = filter, availableFilters = choices, tagInput = tag, appliedTag = tag, appliedTagId = tagId, nextPage = 1, hasMore = false)
        refresh()
    }

    private fun resolveTag(label: String) {
        job?.cancel()
        tagJob?.cancel()
        state = state.copy(rawArticles = emptyList(), tagInput = label, appliedTag = label, appliedTagId = "", availableFilters = taggedFilters, nextPage = 1, hasMore = false, loading = true, loadingMore = false, error = null)
        tagJob = scope.launch {
            try {
                var page = 1
                while (true) {
                    val r = articleRead { ArticlePages.tags(owner, page) }
                    val match = r.rows().firstOrNull { it.optString("title").trim().equals(label, ignoreCase = true) }
                    val id = match?.optString("id")?.trim().orEmpty()
                    if (id.isNotEmpty()) {
                        tagIds[label.lowercase()] = id
                        state = state.copy(loading = false)
                        select(state.filter.key, label, id)
                        return@launch
                    }
                    if (!r.optBoolean("more") || page >= 100) {
                        state = state.copy(filter = taggedFilters.firstOrNull { it.key == state.filter.key } ?: taggedFilters.first(), loading = false)
                        return@launch
                    }
                    page += 1
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                state = state.copy(loading = false, error = e.articleError())
            }
        }
    }

    fun refresh() {
        if (state.appliedTag.isNotBlank() && state.appliedTagId.isBlank()) {
            resolveTag(state.appliedTag)
            return
        }
        request(append = false)
    }

    fun loadMore() {
        if (state.hasMore && !state.loading && !state.loadingMore) request(append = true)
    }

    private fun request(append: Boolean) {
        job?.cancel()
        val current = state
        val page = if (append) current.nextPage else 1
        state = current.copy(loading = !append, loadingMore = append, error = null)
        job = scope.launch {
            try {
                val r = articleRead { ArticlePages.feed(owner, requestKey(current.filter.key, current.appliedTagId), current.appliedTagId, page) }
                val rows = r.rows().map { it.toRow() }.filter { it.id.isNotBlank() }
                state = state.copy(
                    rawArticles = ((if (append) current.rawArticles else emptyList()) + rows).distinctBy { it.id },
                    loading = false,
                    loadingMore = false,
                    hasMore = r.optBoolean("more"),
                    nextPage = page + 1,
                )
                rows.forEach { summaries.record(it.id, it.title, it.preview) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                state = state.copy(loading = false, loadingMore = false, error = e.articleError())
            }
        }
    }

    private fun requestKey(key: String, tag: String): String = when (key) {
        "good" -> "hot"
        "perfect" -> if (tag.isBlank()) "perfect" else "hot"
        else -> key
    }

    private fun org.json.JSONObject.toRow(): ArticleRow {
        val a = getJSONObject("author")
        val tags = optString("tags")
        val articleId = getString("id")
        return ArticleRow(
            id = articleId,
            title = getString("title"),
            preview = optString("preview"),
            author = a.optString("label", a.optString("name")),
            avatar = a.optString("avatar", ""),
            time = articleTime(optLong("createdAt")),
            tags = tags.split(Regex("[,，、]")).map(String::trim).filter(String::isNotEmpty),
            comments = optLong("comments"),
            views = optLong("views"),
            sticky = nullBool("sticky"),
            perfect = nullBool("perfect"),
        )
    }
}



