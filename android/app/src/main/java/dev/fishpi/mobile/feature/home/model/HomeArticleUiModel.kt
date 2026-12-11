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
)
