package dev.fishpi.mobile.shared.content

import dev.fishpi.mobile.compat.content.safeWebSource
import dev.fishpi.mobile.utils.isFishPiHost
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal sealed interface ContentLinkTarget {
    data class Article(val id: String) : ContentLinkTarget
    data class Member(val name: String) : ContentLinkTarget
    data class RoomMessage(val id: String) : ContentLinkTarget
    data class Web(val url: String) : ContentLinkTarget
}

private val articleIdPattern = Regex("[0-9]{1,32}")
private val memberNamePattern = Regex("[A-Za-z0-9_-]+")

internal fun contentLinkTarget(source: String): ContentLinkTarget? {
    val url = safeWebSource(source)?.toHttpUrlOrNull() ?: return null
    if (!url.host.isFishPiHost() || url.port != if (url.isHttps) 443 else 80) {
        return ContentLinkTarget.Web(url.toString())
    }
    val parts = url.pathSegments.dropLastWhile(String::isEmpty)
    if (parts.size == 2) {
        val (path, id) = parts
        when {
            path == "article" && articleIdPattern.matches(id) -> return ContentLinkTarget.Article(id)
            path == "member" && memberNamePattern.matches(id) -> return ContentLinkTarget.Member(id)
        }
    }
    if (parts == listOf("cr")) {
        val id = url.fragment?.takeIf { it.startsWith("chatroom") }?.removePrefix("chatroom")
        if (id != null && id.isNotBlank() && id.length <= 128 && id.none { it.isWhitespace() || it.isISOControl() }) {
            return ContentLinkTarget.RoomMessage(id)
        }
    }
    return ContentLinkTarget.Web(url.toString())
}
