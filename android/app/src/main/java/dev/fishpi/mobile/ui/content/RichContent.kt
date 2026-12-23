package dev.fishpi.mobile.ui.content

import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.text.Html
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.ImageSpan
import android.text.style.URLSpan
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.asDrawable
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dev.fishpi.mobile.FishPiImageUrls
import dev.fishpi.mobile.FishPiOriginalImage
import dev.fishpi.mobile.compat.content.*
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitButton
import dev.fishpi.mobile.ui.kit.KitRadius
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.overlay.LocalMediaOverlay
import dev.fishpi.mobile.utils.isDirectVideoUrl
import dev.fishpi.mobile.utils.renderFishPiEmojiShortcodes
import dev.fishpi.mobile.utils.toFishPiMemberNameOrNull
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.core.MarkwonTheme
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.html.HtmlPlugin

@Composable
internal fun RichContent(source: String, onOpenUser: (String) -> Unit, modifier: Modifier = Modifier, markdown: Boolean = false, onOpenLink: ((String) -> Unit)? = null, textSize: TextUnit? = null, emojiImages: Map<String, String> = emptyMap()) {
    val parts = remember(source, markdown) { contentBlocks(source, markdown) }
    val images = remember(parts) { parts.filterIsInstance<ContentBlock.Asset>().filterNot { it.video }.map { it.src } }
    val media = LocalMediaOverlay.current
    val navigation = LocalContentNavigation.current
    var preview by remember(source) { mutableStateOf<String?>(null) }
    val open: (String) -> Unit = { raw -> safeWebSource(raw)?.let { url ->
        when {
            navigation?.open(url) == true -> Unit
            navigation == null && url.toFishPiMemberNameOrNull() != null -> onOpenUser(requireNotNull(url.toFishPiMemberNameOrNull()))
            onOpenLink != null -> onOpenLink(url)
            else -> preview = url
        }
    } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        var ordinal = 0
        parts.forEach { p -> when (p) {
            is ContentBlock.Body -> if (p.value.isNotBlank()) RichBody(p.value, markdown, open, textSize ?: MaterialTheme.typography.bodyMedium.fontSize, emojiImages)
            is ContentBlock.Asset -> if (p.video) VideoCard(p.label) { media.openVideo(p.src) } else {
                val index = ordinal++
                val isGif = p.src.hasGifSuffix()
                val preview = remember(p.src) { if (isGif) gifPreviewSource(p.src) else p.src }
                Box(Modifier.fillMaxWidth().aspectRatio(1.6f).clip(MaterialTheme.shapes.medium).clickable { media.open(images, index) }) {
                    AsyncImage(model = preview, imageLoader = rememberFishPiImageLoader(), contentDescription = p.label.ifBlank { "查看图片 ${index + 1}" },
                        contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    if (isGif) Text("GIF", modifier = Modifier.align(Alignment.BottomEnd).padding(KitSpacing.xs).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 6.dp, vertical = 2.dp),
                        color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        } }
    }
    preview?.let { SafeLinkPreview(it) { preview = null } }
}

@Composable
internal fun VideoCard(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(KitRadius.tile)).background(Color.Black).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.88f)), contentAlignment = Alignment.Center) {
            Icon(PlayTriangle, contentDescription = "播放视频", tint = Color.Black, modifier = Modifier.size(26.dp))
        }
        Text(label.ifBlank { "视频" }, color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.BottomStart).padding(KitSpacing.sm))
    }
}

private val PlayTriangle: ImageVector = ImageVector.Builder("Play", 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes("M8 5v14l11-7z"), fill = SolidColor(Color.White))
    .build()

private val inlineTag = Regex("""<img\b[^>]*?\s(?:src|data-src)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))[^>]*>""", RegexOption.IGNORE_CASE)

@Composable
private fun RichBody(source: String, markdown: Boolean, open: (String) -> Unit, textSize: TextUnit, emojiImages: Map<String, String>) {
    val context = LocalContext.current
    val loader = rememberFishPiImageLoader()
    val currentOpen by rememberUpdatedState(open)
    val ink = Kit.colors.text.toArgb()
    val link = Kit.colors.link.toArgb()
    val font = textSize.value
    val engine = remember(context, link) { Markwon.builder(context).usePlugin(HtmlPlugin.create()).usePlugin(TablePlugin.create(context)).usePlugin(object : AbstractMarkwonPlugin() {
        override fun configureConfiguration(builder: MarkwonConfiguration.Builder) { builder.linkResolver { _, url -> currentOpen(url) } }
        override fun configureTheme(builder: MarkwonTheme.Builder) { builder.linkColor(link) }
    }).build() }
    val parsed = remember(source, markdown, engine, emojiImages) {
        val inline = mutableListOf<String>()
        val body = inlineImages(source.renderFishPiEmojiShortcodes(emojiImages)) { uri ->
            if (uri == null) "[图片]" else { inline.add(uri); "\uFFFC" }
        }
        val text = if (markdown) engine.toMarkdown(body) else Html.fromHtml(body, Html.FROM_HTML_MODE_COMPACT)
        val result = SpannableStringBuilder(text.trimEnd())
        for (span in result.getSpans(0, result.length, URLSpan::class.java)) {
            val start = result.getSpanStart(span); val end = result.getSpanEnd(span)
            result.removeSpan(span)
            result.setSpan(object : ClickableSpan() { override fun onClick(widget: View) = currentOpen(span.url) }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        fun linkify(start: Int, end: Int, url: String) {
            if (end <= start || safeWebSource(url) == null) return
            if (result.getSpans(start, end, Any::class.java).any { span -> span is ClickableSpan || span.javaClass.simpleName.contains("Code") || (span is android.text.style.TypefaceSpan && span.family == "monospace") }) return
            result.setSpan(object : ClickableSpan() { override fun onClick(widget: View) = currentOpen(url) }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val urls = android.util.Patterns.WEB_URL.matcher(result)
        while (urls.find()) {
            val url = urls.group().orEmpty()
            if (url.startsWith("http://", true) || url.startsWith("https://", true)) linkify(urls.start(), urls.end(), url)
        }
        dev.fishpi.mobile.utils.FishPiMentionRegex.findAll(result).forEach { mention ->
            linkify(mention.range.first, mention.range.last + 1, "https://fishpi.cn/member/${mention.groupValues[1]}")
        }
        result to inline.toList()
    }
    if (parsed.first.isBlank()) return
    var host by remember { mutableStateOf<TextView?>(null) }
    var inline by remember(parsed) { mutableStateOf<Map<Int, Drawable>>(emptyMap()) }
    val animated = remember(parsed) { mutableListOf<Drawable>() }
    val edge = with(LocalDensity.current) { (textSize.toPx() * 1.45f).toInt().coerceAtLeast(1) }
    LaunchedEffect(parsed, edge) {
        val loaded = linkedMapOf<Int, Drawable>()
        var at = -1
        parsed.second.forEach { url ->
            at = parsed.first.indexOf('\uFFFC', at + 1)
            val place = at
            if (place < 0) return@forEach
            val image = loader.execute(ImageRequest.Builder(context).data(url).size(edge, edge).apply { extras.set(FishPiOriginalImage, true) }.build()).image ?: return@forEach
            loaded[place] = image.asDrawable(context.resources).mutate().also { it.setBounds(0, 0, edge, edge) }
        }
        val target = host
        animated.clear()
        loaded.forEach { (_, drawable) ->
            if (drawable is Animatable && target != null) {
                drawable.callback = object : Drawable.Callback {
                    override fun invalidateDrawable(who: Drawable) { target.invalidate() }
                    override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) { target.postDelayed(what, (`when` - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0)) }
                    override fun unscheduleDrawable(who: Drawable, what: Runnable) { target.removeCallbacks(what) }
                }
                animated.add(drawable)
                drawable.start()
            }
        }
        inline = loaded
    }
    DisposableEffect(parsed) {
        onDispose { animated.forEach { (it as? Animatable)?.stop(); it.callback = null }; animated.clear() }
    }
    AndroidView(
        factory = { TextView(it).apply { includeFontPadding = false; setPadding(0, 0, 0, 0); movementMethod = LinkMovementMethod.getInstance() } },
        modifier = Modifier.fillMaxWidth(),
        update = { v ->
            host = v
            v.setTextColor(ink)
            v.setLinkTextColor(link)
            v.setTextSize(TypedValue.COMPLEX_UNIT_SP, font)
            v.setLineSpacing(0f, 1.18f)
            val spans = SpannableStringBuilder(parsed.first)
            inline.forEach { (place, drawable) -> if (place < spans.length) spans.setSpan(ImageSpan(drawable), place, place + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            if (markdown) engine.setParsedMarkdown(v, spans) else v.text = spans
        },
    )
}

private fun String.hasGifSuffix(): Boolean = substringBefore('?').endsWith(".gif", ignoreCase = true)

private fun gifPreviewSource(source: String): String = if ('?' in source) source else FishPiImageUrls.rhyPicThumbnail(source, 1024)
