package dev.fishpi.mobile.compat.content

import androidx.compose.runtime.staticCompositionLocalOf
import dev.fishpi.mobile.shared.content.ContentLinkTarget
import dev.fishpi.mobile.shared.content.contentLinkTarget

internal class ContentNavigation(
    private val user: (String) -> Unit,
    private val article: (String) -> Unit,
    private val roomMessage: ((String) -> Unit)? = null,
) {
    fun open(source: String): Boolean = open(contentLinkTarget(source))

    fun open(target: ContentLinkTarget?): Boolean = when (target) {
        is ContentLinkTarget.Article -> { article(target.id); true }
        is ContentLinkTarget.Member -> { user(target.name); true }
        is ContentLinkTarget.RoomMessage -> roomMessage?.let { it(target.id); true } ?: false
        else -> false
    }
}

internal val LocalContentNavigation = staticCompositionLocalOf<ContentNavigation?> { null }
