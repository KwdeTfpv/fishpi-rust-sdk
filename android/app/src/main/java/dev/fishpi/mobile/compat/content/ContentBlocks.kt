package dev.fishpi.mobile.compat.content

import dev.fishpi.mobile.shared.content.safeWebSource
import android.text.Html
import dev.fishpi.mobile.utils.isDirectVideoUrl

internal sealed interface ContentBlock {
    data class Body(val value: String) : ContentBlock
    data class Asset(val src: String, val label: String, val video: Boolean) : ContentBlock
}

private val token = Regex("""(?ms)^ {0,3}(`{3,}|~{3,})[^\n]*\n.*?(?:^ {0,3}\1[ \t]*(?=\n|$)|\z)|(`+)[^\n]*?\2|<pre\b[^>]*>.*?</pre\s*>|<code\b[^>]*>.*?</code\s*>|<img\b(?:[^>"']|"[^"]*"|'[^']*')*>|<video\b[^>]*>(?:.*?</video\s*>|)|!\[([^\]\n]*)]\(\s*(?:<([^>\n]+)>|((?:[^()\s]|\([^()\s]*\))+))(?:\s+['"][^'"]*['"])?\s*\)""", RegexOption.IGNORE_CASE)
internal fun inlineImages(source: String, image: (String?) -> String): String = token.replace(source) { match ->
    if (!match.value.startsWith("<img", true)) match.value else {
        val attrs = attr.findAll(match.value).associate { a -> a.groupValues[1].lowercase() to a.groupValues.drop(2).firstOrNull { it.isNotEmpty() }.orEmpty() }
        val raw = attrs["src"] ?: attrs["data-src"].orEmpty()
        image(safeWebSource(Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString()))
    }
}

private val attr = Regex("""(?:\s+)([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
internal fun contentBlocks(source: String, markdown: Boolean): List<ContentBlock> = buildList {
    var last = 0
    for (match in token.findAll(source)) {
        val text = match.value
        val image = text.startsWith("<img", true)
        val video = text.startsWith("<video", true)
        if (!image && !video && !(markdown && text.startsWith("!["))) continue
        val attrs = attr.findAll(text).associate { a -> a.groupValues[1].lowercase() to a.groupValues.drop(2).firstOrNull { it.isNotEmpty() }.orEmpty() }
        val raw = attrs["src"] ?: attrs["data-src"] ?: match.groupValues[4].ifBlank { match.groupValues[5] }
        val url = safeWebSource(Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString()) ?: continue
        if (image && (attrs["class"].orEmpty().contains("emoji", true) || url.contains("/emoji/", true) || url.contains("/emojis/", true))) continue
        if (last < match.range.first) add(ContentBlock.Body(source.substring(last, match.range.first)))
        add(ContentBlock.Asset(url, attrs["alt"].orEmpty().ifBlank { match.groupValues[3] }, video || url.isDirectVideoUrl()))
        last = match.range.last + 1
    }
    if (last < source.length) add(ContentBlock.Body(source.substring(last)))
}
