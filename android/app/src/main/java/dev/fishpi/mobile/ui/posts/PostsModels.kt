package dev.fishpi.mobile.ui.posts

internal data class PostSummary(
    val id: String,
    val title: String,
    val preview: String,
    val author: String,
    val avatar: String,
    val time: String,
    val tags: String,
    val commentCount: Long,
    val viewCount: Long,
    val sticky: Boolean,
    val perfect: Boolean,
)

internal data class PostsFilter(val key: String, val label: String)

internal data class PostsListStatus(
    val isLoading: Boolean,
    val isLoadingMore: Boolean,
    val isEmpty: Boolean,
    val canLoadMore: Boolean,
    val error: String?,
)

internal data class PostsState(
    val articles: List<PostSummary>,
    val filter: PostsFilter,
    val availableFilters: List<PostsFilter>,
    val tagInput: String,
    val appliedTag: String,
    val list: PostsListStatus,
)

internal data class PostDraft(val id: String, val title: String, val summary: String, val tags: String)

