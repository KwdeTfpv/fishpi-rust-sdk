package dev.fishpi.mobile.feature.home.mapper

import dev.fishpi.mobile.data.HomeArticleRow
import dev.fishpi.mobile.data.HotCommentRow
import dev.fishpi.mobile.feature.home.model.HomeArticleUiModel
import dev.fishpi.mobile.feature.home.model.HomeHotCommentUiModel
import dev.fishpi.mobile.utils.toChatTimeLabel

internal fun HomeArticleRow.toHomeArticleUiModel() = HomeArticleUiModel(
    id, title, if (anonymous) "匿名" else author, createdAt.toChatTimeLabel(), tags, comments,
    sticky = pinned == true, perfect = perfect == true,
    nickname = if (anonymous) "" else nickname,
    avatar = if (anonymous) "" else avatar,
    preview = preview,
    views = views,
)

internal fun HotCommentRow.toHomeHotCommentUiModel() = HomeHotCommentUiModel(
    articleId, articleTitle, commentId,
    author = author,
    nickname = nickname,
    avatar = avatar,
    content = content,
    time = createdAt.toChatTimeLabel(),
    upCount = upCount,
)
