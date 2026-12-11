package dev.fishpi.mobile.domain.privatechat

import dev.fishpi.mobile.compat.content.safeWebSource
import dev.fishpi.mobile.data.ChatMedia
import dev.fishpi.mobile.data.ChatMediaKind
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.utils.MarkdownMediaType
import dev.fishpi.mobile.utils.extractImageTokens
import dev.fishpi.mobile.utils.extractMarkdownAndPlainUrls
import dev.fishpi.mobile.utils.isDirectVideoUrl

internal fun String.privateDisplay(): String {
    val escaped = replace("<", "&lt;")
    val tokens = escaped.extractImageTokens()
    if (tokens.none { safeWebSource(it.url) == null }) return escaped
    return buildString {
        var start = 0
        for (token in tokens) {
            append(escaped, start, token.start)
            if (safeWebSource(token.url) == null) append("[媒体地址不可用]") else append(escaped, token.start, token.end)
            start = token.end
        }
        append(escaped, start, escaped.length)
    }
}

internal fun String.privateMedia(): List<ChatMedia> {
    val images = extractImageTokens().mapNotNull { token -> safeWebSource(token.url)?.let { url ->
        ChatMedia(if (token.type == MarkdownMediaType.Video) ChatMediaKind.Video else ChatMediaKind.Image, url)
    } }
    val urls = images.map { it.url }.toSet()
    return (images + extractMarkdownAndPlainUrls().mapNotNull(::safeWebSource).filterNot(urls::contains).map {
        ChatMedia(if (it.isDirectVideoUrl()) ChatMediaKind.Video else ChatMediaKind.Link, it)
    }).distinct()
}
