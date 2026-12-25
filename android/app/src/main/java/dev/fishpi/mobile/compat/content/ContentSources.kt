package dev.fishpi.mobile.compat.content

import android.net.Uri
import androidx.compose.runtime.staticCompositionLocalOf
import dev.fishpi.mobile.utils.cleanMarkdownUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun safeMarkdownUrl(raw: String) = safeWebSource(raw.cleanMarkdownUrl().removeSurrounding("<", ">"))

internal fun safeWebSource(raw: String): String? {
    val text = raw.trim()
    if (text.isEmpty() || text.any { it.isWhitespace() || it.code < 32 || it.code in 0x7f..0x9f || it.code in 0x202a..0x202e || it.code in 0x2066..0x2069 || it == '\\' }) return null
    if (!text.startsWith('/') && !text.startsWith("http://", true) && !text.startsWith("https://", true)) return null
    val value = when {
        text.startsWith("//") -> "https:$text"
        text.startsWith("/") -> "https://fishpi.cn$text"
        else -> text
    }
    val url = value.toHttpUrlOrNull() ?: return null
    return url.toString().takeIf { url.username.isEmpty() && url.password.isEmpty() }
}

internal class ContentSources {
    private val picked = mutableSetOf<String>()
    fun allowPicked(uri: Uri): String {
        if (uri.scheme == "content") picked.add(uri.toString())
        return uri.toString()
    }
    fun resolve(value: String): String? = if (value in picked) value else safeWebSource(value)
}

internal val LocalContentSources = staticCompositionLocalOf<ContentSources> { error("ContentSources missing") }
