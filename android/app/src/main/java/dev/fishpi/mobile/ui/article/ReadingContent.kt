package dev.fishpi.mobile.ui.article

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.domain.article.ReadingComment
import dev.fishpi.mobile.domain.article.ReadingArticle
import dev.fishpi.mobile.domain.article.ArticleInteraction
import dev.fishpi.mobile.domain.article.ArticleReader
import dev.fishpi.mobile.domain.article.ArticleLinkSummaries
import dev.fishpi.mobile.shared.content.ContentLinkTarget
import dev.fishpi.mobile.shared.content.contentLinkTarget
import dev.fishpi.mobile.ui.components.FishPiAsyncImage
import dev.fishpi.mobile.ui.content.RichContent
import dev.fishpi.mobile.ui.content.VideoCard
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.overlay.LocalMediaOverlay
import dev.fishpi.mobile.ui.overlay.rememberImagePreview
import dev.fishpi.mobile.utils.ArticleContentToken
import dev.fishpi.mobile.utils.MarkdownImageRegex
import dev.fishpi.mobile.utils.articleContentTokens
import dev.fishpi.mobile.utils.cleanMarkdownUrl
import dev.fishpi.mobile.utils.serverEmojiImages
import dev.fishpi.mobile.shared.content.safeMarkdownUrl

internal val LocalArticleLinkSummaries = staticCompositionLocalOf<ArticleLinkSummaries?> { null }

internal fun ReadingComment.label() = author.ifBlank { displayName.ifBlank { userName.ifBlank { "匿名用户" } } }

@Composable
internal fun ArticleAvatar(url: String, name: String, compact: Boolean = false) {
    val size = if (compact) KitSpacing.touch - KitSpacing.md else KitSpacing.touch - KitSpacing.sm
    val model = safeMarkdownUrl(url)
    if (model != null) FishPiAsyncImage(model, null, Modifier.size(size), shape = CircleShape)
    else Box(Modifier.size(size).background(Kit.colors.raised, CircleShape), contentAlignment = Alignment.Center) { Text(name.take(1), color = Kit.colors.onRaised) }
}

internal class ArticleProseContent(
    val tokens: List<ArticleContentToken>,
    val gallery: List<String>,
    val emojiImages: Map<String, String>,
)

@Composable
internal fun rememberArticleProseContent(source: String, images: List<String>, links: List<String>, contentHtml: String = ""): ArticleProseContent {
    val emojiImages = remember(contentHtml) { serverEmojiImages(contentHtml) }
    val tokens = remember(source, images, links) {
        var index = 0
        val resolved = MarkdownImageRegex.replace(source) { match ->
            val raw = match.groupValues.getOrNull(1).orEmpty()
            val url = safeMarkdownUrl(raw.substringBefore(' ').cleanMarkdownUrl()) ?: images.getOrNull(index)?.let(::safeMarkdownUrl)
            index++; if (url == null || raw.isEmpty()) match.value else match.value.replace(raw, url)
        }
        resolved.articleContentTokens(links, images)
    }
    val gallery = remember(images, tokens) { (images + tokens.filterIsInstance<ArticleContentToken.Image>().map { it.url }).mapNotNull(::safeMarkdownUrl).distinct() }
    return remember(tokens, gallery, emojiImages) { ArticleProseContent(tokens, gallery, emojiImages) }
}

@Composable
internal fun ArticleToken(token: ArticleContentToken, gallery: List<String>, onOpenUser: (String) -> Unit, onLink: (String) -> Unit, emojiImages: Map<String, String> = emptyMap()) {
    val media = LocalMediaOverlay.current
    val summaries = LocalArticleLinkSummaries.current
    when (token) {
        is ArticleContentToken.Text -> RichContent(source = token.markdown, onOpenUser = onOpenUser, markdown = true, onOpenLink = onLink, textSize = MaterialTheme.typography.bodyLarge.fontSize, emojiImages = emojiImages)
        is ArticleContentToken.Image -> safeMarkdownUrl(token.url)?.let { url ->
            val preview = rememberImagePreview(url)
            FishPiAsyncImage(
                url,
                "查看正文图片",
                Modifier.fillMaxWidth().aspectRatio(1.86f).clip(RoundedCornerShape(14.dp)).clickable {
                    media.open(gallery, gallery.indexOf(url), preview.frame())
                },
                retryable = true,
                preview = preview,
            )
        }
        is ArticleContentToken.Video -> safeMarkdownUrl(token.url)?.let { url -> VideoCard(token.label) { media.openVideo(url) } }
        is ArticleContentToken.LinkPreview -> safeMarkdownUrl(token.url)?.let { url ->
            val article = contentLinkTarget(url) as? ContentLinkTarget.Article
            val summary = article?.let { summaries?.find(it.id) }
            KitLinkPreview(
                label = if (summary != null) "摸鱼派 · 帖子" else linkHostOf(url),
                title = summary?.title.orEmpty(),
                description = summary?.description ?: linkPathOf(url),
                onOpen = { onLink(url) },
            )
        }
    }
}

@Composable
internal fun ArticleProse(source: String, images: List<String>, links: List<String>, onOpenUser: (String) -> Unit, onLink: (String) -> Unit, contentHtml: String = "") {
    val content = rememberArticleProseContent(source, images, links, contentHtml)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
        content.tokens.forEach { token -> ArticleToken(token, content.gallery, onOpenUser, onLink, content.emojiImages) }
    }
}

@Composable
internal fun ArticleMetadata(reader: ArticleReader, detail: ReadingArticle, onOpenUser: (String) -> Unit, showByline: Boolean = true) {
    val c = Kit.colors
    Text(detail.title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    if (showByline) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val author = detail.author.ifBlank { "匿名作者" }
        Row(Modifier.weight(1f).clickable(enabled = detail.authorUserName.isNotBlank()) { onOpenUser(detail.authorUserName) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            ArticleAvatar(detail.avatar, author)
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(author, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    val heat = reader.heat
                    val metaLine = listOfNotNull(
                        detail.time.takeIf(String::isNotBlank)?.let { "$it 发布" },
                        heat?.let { "热度 $it" } ?: reader.heatError?.let { "热度不可用" },
                    ).joinToString(" · ")
                    if (metaLine.isNotBlank()) Text(metaLine, style = MaterialTheme.typography.labelMedium, color = c.muted)
                    if (reader.heatError != null) {
                        Text(
                            "重试",
                            Modifier.clickable(onClickLabel = "重试热度", onClick = reader::refreshHeat),
                            style = MaterialTheme.typography.labelMedium,
                            color = c.link,
                        )
                    }
                }
            }
        }
        KitTextAction(if (detail.watching) "已关注" else "+ 关注", { reader.act(ArticleInteraction.Watch) }, enabled = reader.canAct && !detail.watching, compact = true)
    }
    val tags = detail.tags.split(',', '，').filter(String::isNotBlank)
    if (tags.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) { tags.forEach {
        Text("# ${it.trim()}", style = MaterialTheme.typography.labelLarge, color = c.link)
    } }
}

@Composable
internal fun ArticleComment(reader: ArticleReader, comment: ReadingComment, replied: ReadingComment?, onOpenUser: (String) -> Unit, onLink: (String) -> Unit, onReply: () -> Unit, onThank: () -> Unit, onReport: () -> Unit) {
    val replying = reader.reply?.id == comment.id
    val interaction = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().background(if (replying) Kit.colors.accent.copy(alpha = 0.06f) else Color.Transparent).padding(vertical = KitSpacing.md), horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        val user = comment.userName
        Box(Modifier.clickable(enabled = user.isNotBlank()) { onOpenUser(user) }) { ArticleAvatar(comment.avatar, comment.label(), true) }
        Column(
            Modifier.weight(1f).clickable(interactionSource = interaction, indication = null, enabled = reader.canWrite, onClickLabel = "回复 ${comment.label()}", onClick = onReply),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.xs),
        ) {
            Text(comment.label(), Modifier.clickable(enabled = user.isNotBlank()) { onOpenUser(user) }, fontWeight = FontWeight.SemiBold)
            if (comment.time.isNotBlank()) Text(comment.time, style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
            if (comment.replyId.isNotBlank()) Text("回复 ${replied?.label() ?: "评论 ${comment.replyId}"}", color = Kit.colors.link, style = MaterialTheme.typography.labelMedium)
            ArticleProse(comment.content.orEmpty(), comment.imageUrls, comment.linkUrls, onOpenUser, onLink, comment.contentHtml)
            Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                val thanked = comment.thanked == true
                CommentAction(KitIcons.ArrowBendUpLeft, "回复", reader.canWrite, onReply)
                CommentAction(KitIcons.ThumbUp, if (comment.voteState == 1) "取消赞" else "赞", reader.canAct, { reader.act(ArticleInteraction.Like, comment) }, comment.goodCount, comment.voteState == 1)
                CommentAction(KitIcons.ThumbDown, if (comment.voteState == -1) "取消踩" else "踩", reader.canAct, { reader.act(ArticleInteraction.Dislike, comment) }, comment.badCount, comment.voteState == -1)
                CommentAction(KitIcons.HandHeart, if (thanked) "已感谢" else "感谢", reader.canAct && !thanked && !reader.isAuthor(comment.uid), onThank, comment.thankCount, thanked)
                CommentAction(KitIcons.Info, "举报", comment.id.isNotBlank(), onReport)
            }
        }
    }
}

@Composable
private fun CommentAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit, count: Long? = null, active: Boolean = false) {
    val tint = when { !enabled -> Kit.colors.muted.copy(alpha = 0.45f); active -> Kit.colors.accent; else -> Kit.colors.muted }
    Row(
        Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClickLabel = label, onClick = onClick)
            .padding(horizontal = KitSpacing.sm, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs),
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(16.dp), tint = tint)
        if (count != null) Text(count.toString(), style = MaterialTheme.typography.labelMedium, color = tint, fontWeight = FontWeight.SemiBold)
    }
}
