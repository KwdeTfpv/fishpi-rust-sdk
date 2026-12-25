package dev.fishpi.mobile.shared.message

import dev.fishpi.mobile.shared.content.safeMarkdownUrl
import dev.fishpi.mobile.data.ChatMediaKind
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.utils.MarkdownMediaToken
import dev.fishpi.mobile.utils.MarkdownMediaType
import dev.fishpi.mobile.utils.cleanImageSplitTextSegment
import dev.fishpi.mobile.utils.extractImageTokens
import dev.fishpi.mobile.utils.toPlainMessageText
import dev.fishpi.mobile.utils.extractMarkdownAndPlainUrls
import dev.fishpi.mobile.utils.isDirectImageUrl
import dev.fishpi.mobile.utils.normalizeWebUrl
import dev.fishpi.mobile.utils.toChatTimeLabelOrNull

internal data class ChatMessageRenderHints(
    val previewLinks: List<String> = emptyList(),
    val videoLinks: List<String> = emptyList(),
    val clientLabel: String = "",
    val timeLabel: String = "",
    val markdownContent: String = "",
    val plainFallback: String = "",
    val avatarModel: Any? = null,
    val imageTokens: List<MarkdownMediaToken> = emptyList(),
    val isMediaOnly: Boolean = false,
    val attachmentLinks: List<String> = emptyList(),
    val sharedArticle: SharedArticleLink? = null,
)

internal fun ChatRoomMessage.toRenderHints(
    revoked: Boolean = false,
    avatarModel: Any? = null,
): ChatMessageRenderHints {
    val markdownContent = renderSource.trim().withMediaImages(media)
    val imageTokens = markdownContent.extractImageTokens()
    val inlineVideoLinks = imageTokens
        .filter { it.type == MarkdownMediaType.Video }
        .map { it.url.normalizeWebUrl() }
    val videoLinks = previewVideoUrls().filterNot(inlineVideoLinks::contains)
    val plainFallback = markdownContent.toPlainMessageText()
    val previewLinks = previewLinkUrls().filterNot(videoLinks::contains)
    val inlineLinks = if (previewLinks.isEmpty()) emptySet() else inlineMessageLinks(markdownContent)
    val hints = ChatMessageRenderHints(
        previewLinks = previewLinks,
        attachmentLinks = previewLinks.mapNotNull(::safeMarkdownUrl).distinct().filterNot(inlineLinks::contains),
        videoLinks = videoLinks,
        clientLabel = client.cleanClientType(),
        timeLabel = time.toMessageTimeLabelOrNull().orEmpty(),
        markdownContent = markdownContent,
        plainFallback = plainFallback,
        avatarModel = avatarModel,
        imageTokens = imageTokens,
        isMediaOnly = computeIsMediaOnly(
            revoked = revoked,
            hasRedPacket = redPacket != null,

            markdownContent = markdownContent,
            plainFallback = plainFallback,
            hasVideoLinks = videoLinks.isNotEmpty(),
            imageTokens = imageTokens,
        ),
    )
    val article = if (revoked) null else sharedArticleLink(hints)
    return if (article == null) hints else hints.copy(sharedArticle = article)
}

private fun String.withMediaImages(media: List<dev.fishpi.mobile.data.ChatMedia>): String {
    val existing = extractImageTokens()
        .filter { it.type == MarkdownMediaType.Image }
        .map { it.url.normalizeWebUrl() }
        .toSet()
    val missing = media
        .asSequence()
        .filter { it.kind == ChatMediaKind.Image }
        .map { it.url.normalizeWebUrl() }
        .filter { it.isNotBlank() && it !in existing }
        .distinct()
        .toList()
    if (missing.isEmpty()) return this
    return buildString {
        append(trim())
        if (isNotBlank()) append("\n\n")
        missing.forEach { url -> append("![图片](").append(url).append(")\n") }
    }.trim()
}

private fun computeIsMediaOnly(
    revoked: Boolean,
    hasRedPacket: Boolean,
    markdownContent: String,
    plainFallback: String,
    hasVideoLinks: Boolean,
    imageTokens: List<MarkdownMediaToken>,
): Boolean {
    if (revoked || hasRedPacket) return false
    val markdown = markdownContent.trim()
    val text = plainFallback.trim()
    val hasRenderableMedia = imageTokens.any {
        it.type == MarkdownMediaType.Image || it.type == MarkdownMediaType.Video
    } || hasVideoLinks
    if (!hasRenderableMedia) return false
    val stripped = buildString {
        var cursor = 0
        imageTokens.forEach { token ->
            if (token.start > cursor) {
                append(markdown.substring(cursor, token.start.coerceAtMost(markdown.length)))
            }
            cursor = token.end.coerceAtMost(markdown.length)
        }
        if (cursor < markdown.length) {
            append(markdown.substring(cursor))
        }
    }.cleanImageSplitTextSegment().trim()
    val hasBodyText = if (markdown.isNotBlank()) {
        stripped.isNotBlank()
    } else {
        text.isNotBlank()
    }
    return !hasBodyText
}

internal fun previewableContentLinkUrls(
    content: String,
    linkUrls: List<String>,
    imageUrls: List<String>,
    renderableImageUrls: List<String>,
): List<String> = filterPreviewLinks(
    candidates = linkUrls + content.extractMarkdownAndPlainUrls(),
    imageUrls = imageUrls + renderableImageUrls,
)

private fun ChatRoomMessage.previewLinkUrls(): List<String> =
    filterPreviewLinks(mediaUrls(ChatMediaKind.Link), mediaUrls(ChatMediaKind.Image))

private fun filterPreviewLinks(candidates: List<String>, imageUrls: List<String>): List<String> {
    val images = imageUrls
        .map(String::normalizeWebUrl)
        .toSet()
    return candidates
        .map(String::normalizeWebUrl)
        .filter(String::isNotBlank)
        .distinct()
        .filterNot(images::contains)
        .filterNot { it.isDirectImageUrl() }
        .filterNot(::isMentionProfileUrl)
        .filterNot(::isFishPiInternalJumpUrl)
}

private fun ChatRoomMessage.previewVideoUrls(): List<String> {
    return media
        .filter { it.kind == ChatMediaKind.Video }
        .map { it.url.normalizeWebUrl() }
        .filter(String::isNotBlank)
        .distinct()
        .toList()
}

private fun isMentionProfileUrl(url: String): Boolean {
    return runCatching {
        val uri = java.net.URI(url)
        val host = uri.host.orEmpty().lowercase()
        val path = uri.path.orEmpty().trimEnd('/').lowercase()
        val isFishPiHost = host == "fishpi.cn" || host.endsWith(".fishpi.cn")
        isFishPiHost && (path == "/member" || path.startsWith("/member/"))
    }.getOrDefault(false)
}

private fun isFishPiInternalJumpUrl(url: String): Boolean {
    return runCatching {
        val uri = java.net.URI(url)
        val host = uri.host.orEmpty().lowercase()
        val path = uri.path.orEmpty().trimEnd('/').lowercase()
        val fragment = uri.fragment.orEmpty().lowercase()
        val isFishPiHost = host == "fishpi.cn" || host.endsWith(".fishpi.cn")
        isFishPiHost && (
            (path == "/cr" && fragment.startsWith("chatroom")) ||
                (path == "/chat" && fragment.isNotBlank())
            )
    }.getOrDefault(false)
}

private fun String.cleanClientType(): String {
    return trim()
        .removePrefix("client:")
        .removePrefix("Client:")
        .replace('_', ' ')
}

internal fun ChatRoomMessage.allRenderableImageUrls(): List<String> {
    val inline = content
        .extractImageTokens()
        .filter { it.type == MarkdownMediaType.Image }
        .map { it.url.normalizeWebUrl() }
    return (inline + media.filter { it.kind == ChatMediaKind.Image }.map { it.url.normalizeWebUrl() })
        .filter { it.isNotBlank() }
        .distinct()
}

private fun String.toMessageTimeLabelOrNull(): String? {
    return toChatTimeLabelOrNull(includeSeconds = true)
}

