package dev.fishpi.mobile.shared.message

import dev.fishpi.mobile.compat.content.safeWebSource
import dev.fishpi.mobile.data.ChatContentKind
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.shared.content.ContentLinkTarget
import dev.fishpi.mobile.shared.content.contentLinkTarget
import dev.fishpi.mobile.utils.HtmlAnchorHrefRegex
import dev.fishpi.mobile.utils.MarkdownLinkRegex
import dev.fishpi.mobile.utils.PlainUrlRegex
import dev.fishpi.mobile.utils.cleanImageSplitTextSegment
import dev.fishpi.mobile.utils.cleanMarkdownUrl
import dev.fishpi.mobile.utils.trimUrlPunctuation

internal data class SharedArticleLink(val url: String, val id: String)

internal fun inlineMessageLinks(source: String): Set<String> {
    val anchors = HtmlAnchorHrefRegex.findAll(source).toList()
    val markdown = MarkdownLinkRegex.findAll(source).toList()
    val taggedRanges = (anchors + markdown).map { it.range }
    return buildSet {
        anchors.forEach { it.groupValues[2].messageLinkUrl()?.let(::add) }
        markdown.filterNot { it.value.startsWith('!') }.forEach {
            it.groupValues[1].substringBefore(' ').messageLinkUrl()?.let(::add)
        }
        PlainUrlRegex.findAll(source).forEach { match ->
            if (taggedRanges.none { match.range.first in it }) match.value.trimUrlPunctuation().messageLinkUrl()?.let(::add)
        }
    }
}

internal fun ChatRoomMessage.sharedArticleLink(hints: ChatMessageRenderHints): SharedArticleLink? {
    if (contentKind != ChatContentKind.Markdown || redPacket != null || music != null ||
        hints.imageTokens.isNotEmpty() || hints.videoLinks.isNotEmpty() || hints.previewLinks.size > 1) return null
    val source = renderSource.trim()
    if (source.isNotEmpty() && source.none { it == ':' || it == '(' || it == '<' }) return null
    val text = source.cleanImageSplitTextSegment()
    val raw = when {
        PlainUrlRegex.matches(text) -> text.trimUrlPunctuation()
        text.startsWith('<') && text.endsWith('>') && PlainUrlRegex.matches(text.substring(1, text.lastIndex)) -> text.substring(1, text.lastIndex)
        !text.startsWith('!') -> MarkdownLinkRegex.matchEntire(text)?.groupValues?.get(1)?.substringBefore(' ')
            ?: HtmlAnchorHrefRegex.matchEntire(text)?.groupValues?.get(2)
        else -> null
    }
    val url = if (raw != null) raw.messageLinkUrl() else if (text.isEmpty()) hints.previewLinks.singleOrNull()?.messageLinkUrl() else null
    if (url == null || hints.previewLinks.any { it.messageLinkUrl() != url }) return null
    val article = contentLinkTarget(url) as? ContentLinkTarget.Article ?: return null
    return SharedArticleLink(url, article.id)
}

internal fun String.messageLinkUrl(): String? = safeWebSource(cleanMarkdownUrl().removeSurrounding("<", ">"))
