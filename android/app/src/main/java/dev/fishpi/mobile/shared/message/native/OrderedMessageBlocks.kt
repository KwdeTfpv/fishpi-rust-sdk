package dev.fishpi.mobile.shared.message.native

import dev.fishpi.mobile.data.MusicPreview
import dev.fishpi.mobile.data.RedPacketPreview
import dev.fishpi.mobile.data.ChatContentKind
import dev.fishpi.mobile.domain.article.ArticleLinkSummary
import dev.fishpi.mobile.shared.message.ChatListItem
import dev.fishpi.mobile.utils.MarkdownMediaType
import dev.fishpi.mobile.utils.cleanImageSplitTextSegment

internal sealed interface MessageBlock {
    data class Text(val markdown: String) : MessageBlock
    data class Plain(val value: String) : MessageBlock
    data class Media(val kind: MarkdownMediaType, val url: String) : MessageBlock
    data class Link(val url: String) : MessageBlock
    data class ArticleLink(val url: String, val summary: ArticleLinkSummary) : MessageBlock
    data class Music(val card: MusicPreview) : MessageBlock
    data class Packet(val card: RedPacketPreview) : MessageBlock
}

internal fun ChatListItem.orderedBlocks(findArticle: (String) -> ArticleLinkSummary?): List<MessageBlock> = buildList {
    if (revoked) { add(MessageBlock.Plain("[该消息已撤回]")); return@buildList }
    val hints = renderHints
    val source = hints.markdownContent
    val music = message.music
    val packet = message.redPacket
    fun text(segment: String) {
        val value = segment.cleanImageSplitTextSegment()
        if (value.isBlank()) return
        if (music != null && value in listOf(music.title, music.from, "音乐")) return
        if (packet != null && value in listOf(packet.summary, "【红包消息】")) return
        add(if (message.contentKind == ChatContentKind.Barrage) MessageBlock.Plain(value) else MessageBlock.Text(value))
    }
    var cursor = 0
    for (token in hints.imageTokens) {
        if (token.start < cursor || token.end > source.length) continue
        text(source.substring(cursor, token.start))
        add(MessageBlock.Media(token.type, token.url))
        cursor = token.end
    }
    text(if (source.isEmpty()) hints.plainFallback else source.substring(cursor))
    music?.let { add(MessageBlock.Music(it)) }; packet?.let { add(MessageBlock.Packet(it)) }
    for (url in hints.videoLinks) add(MessageBlock.Media(MarkdownMediaType.Video, url))
    val share = hints.sharedArticle
    val summary = share?.let { findArticle(it.id) }
    if (share != null && summary != null) add(MessageBlock.ArticleLink(share.url, summary))
    for (url in hints.attachmentLinks) {
        if (summary == null || url != share.url) add(MessageBlock.Link(url))
    }
}
