package dev.fishpi.mobile.ui.state

internal data class ListLoadState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = true,
    val error: String? = null,
    val isEmpty: Boolean = false,
) {
    val canLoadMore: Boolean get() = hasMore && !isLoading && !isLoadingMore && !isEmpty

    fun startingLoad(): ListLoadState = copy(isLoading = true, isRefreshing = false, error = null)

    fun refreshing(): ListLoadState = copy(isRefreshing = true, isLoading = false, error = null)

    fun loaded(isEmpty: Boolean): ListLoadState = copy(
        isLoading = false,
        isRefreshing = false,
        isLoadingMore = false,
        error = null,
        isEmpty = isEmpty,
    )

    fun failed(message: String?): ListLoadState = copy(
        isLoading = false,
        isRefreshing = false,
        isLoadingMore = false,
        error = message,
    )

    fun loadingMore(): ListLoadState = copy(isLoadingMore = true, error = null)

    fun loadedMore(isEmpty: Boolean, hasMore: Boolean): ListLoadState = copy(
        isLoading = false,
        isRefreshing = false,
        isLoadingMore = false,
        error = null,
        hasMore = hasMore,
        isEmpty = isEmpty,
    )

    fun exhausted(): ListLoadState = copy(
        isLoading = false,
        isRefreshing = false,
        isLoadingMore = false,
        error = null,
        hasMore = false,
    )
}
