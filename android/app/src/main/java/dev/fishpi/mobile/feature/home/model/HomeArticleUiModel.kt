package dev.fishpi.mobile.feature.home.model

internal data class HomeArticleUiModel(
    val id: String,
    val title: String,
    val author: String,
    val time: String,
    val tags: String,
    val commentCount: Long,
    val sticky: Boolean,
    val perfect: Boolean,
    val nickname: String = "",
    val avatar: String = "",
    val preview: String = "",
    val views: Long = 0,
)

internal data class HomeHotCommentUiModel(
    val articleId: String,
    val articleTitle: String,
    val commentId: String,
    val author: String,
    val nickname: String,
    val avatar: String,
    val content: String,
    val time: String,
    val upCount: Long,
)
