package dev.fishpi.mobile.feature.home.mapper

import dev.fishpi.mobile.data.HomeArticleRow
import dev.fishpi.mobile.feature.home.model.HomeArticleUiModel
import dev.fishpi.mobile.utils.toChatTimeLabel

internal fun HomeArticleRow.toHomeArticleUiModel() = HomeArticleUiModel(
    id, title, if (anonymous) "匿名" else author, createdAt.toChatTimeLabel(), tags, comments,
    sticky = pinned == true, perfect = perfect == true,
)
