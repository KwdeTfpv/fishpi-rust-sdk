package dev.fishpi.mobile.compat.content

import android.net.Uri
import androidx.compose.runtime.staticCompositionLocalOf
import dev.fishpi.mobile.shared.content.safeWebSource

internal class ContentSources {
    private val picked = mutableSetOf<String>()
    fun allowPicked(uri: Uri): String {
        if (uri.scheme == "content") picked.add(uri.toString())
        return uri.toString()
    }
    fun resolve(value: String): String? = if (value in picked) value else safeWebSource(value)
}

internal val LocalContentSources = staticCompositionLocalOf<ContentSources> { error("ContentSources missing") }
