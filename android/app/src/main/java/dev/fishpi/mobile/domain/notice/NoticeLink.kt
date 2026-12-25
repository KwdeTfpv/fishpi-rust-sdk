package dev.fishpi.mobile.domain.notice

import java.net.URI

private const val NOTICE_HOST = "fishpi.cn"

internal sealed interface NoticeLink {
    data class Room(val messageId: String?) : NoticeLink
    data class Article(val id: String) : NoticeLink
    data class User(val name: String) : NoticeLink
    object Points : NoticeLink
    data class Web(val url: String) : NoticeLink
}

internal fun noticeUrl(raw: String, article: NoticeArticle?, comment: NoticeComment?): String {
    val rawUrl = raw
        .ifBlank { article?.permalink.orEmpty() }
        .ifBlank { comment?.permalink.orEmpty() }
    return noticeUri(rawUrl)?.toString().orEmpty()
}

internal fun noticeRoomLink(url: String?): NoticeLink.Room? = noticeUri(url)?.let(::noticeRoomLink)

private fun noticeRoomLink(uri: URI): NoticeLink.Room? =
    if (noticeChatRoom(uri)) NoticeLink.Room(noticeRoomMessageId(uri)) else null

internal fun noticeLink(item: CommunityNotice, legacyArticleId: String): NoticeLink? {
    val uri = noticeUri(item.url)
    uri?.let(::noticeRoomLink)?.let { return it }
    val article = item.article?.id?.takeIf { it.isNotBlank() }
        ?: legacyArticleId.takeIf { it.isNotBlank() }
        ?: item.comment?.articleId?.takeIf { it.isNotBlank() }
        ?: uri?.let(::noticeArticleId)
        ?: noticeUri(item.article?.permalink)?.let(::noticeArticleId)
        ?: noticeUri(item.comment?.permalink)?.let(::noticeArticleId)
    val author = item.actor?.name?.takeIf { it.isNotBlank() } ?: uri?.let(::noticeMemberName)
    return when (item.category) {
        "commented", "reply", "at" -> article?.let(NoticeLink::Article) ?: uri?.toString()?.let(NoticeLink::Web)
        "following" -> author?.let(NoticeLink::User) ?: uri?.toString()?.let(NoticeLink::Web)
        "point" -> NoticeLink.Points
        else -> uri?.let(::noticeArticleId)?.let(NoticeLink::Article) ?: uri?.toString()?.let(NoticeLink::Web)
    }
}

private fun noticeMemberName(uri: URI): String? {
    val parts = uri.path?.split('/') ?: return null
    if (parts.size < 3 || parts[1] !in setOf("u", "member", "user")) return null
    return parts[2].takeIf { it.isNotBlank() }
}

private fun noticeUri(raw: String?): URI? {
    if (raw.isNullOrBlank()) return null
    return runCatching { URI("https://$NOTICE_HOST/").resolve(raw.trim()) }.getOrNull()?.takeIf {
        it.scheme == "https" && it.host == NOTICE_HOST && it.userInfo == null && (it.port == -1 || it.port == 443)
    }
}

private fun noticeArticleId(uri: URI): String? {
    val parts = uri.path?.split('/') ?: return null
    if (parts.size < 3 || parts[1] != "article") return null
    return parts[2].takeIf { it.isNotBlank() }
}

private fun noticeChatRoom(uri: URI): Boolean {
    val path = uri.path?.trimEnd('/') ?: return false
    return path == "/cr" || path == "/chat-room"
}

private fun noticeRoomMessageId(uri: URI): String? {
    val fragment = uri.fragment?.removePrefix("chatroom")?.takeIf(::noticeMessageId)
    if (fragment != null) return fragment
    return uri.rawQuery?.split('&')?.asSequence()
        ?.map { it.split('=', limit = 2) }
        ?.firstOrNull { it.size == 2 && it[0].equals("oId", ignoreCase = true) }
        ?.get(1)
        ?.takeIf(::noticeMessageId)
}

private fun noticeMessageId(value: String): Boolean = value.length in 1..32 && value.all(Char::isDigit)
