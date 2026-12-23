package dev.fishpi.mobile.utils

import com.vdurmont.emoji.EmojiParser

private val emojiTagPattern = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
private val htmlAttribute = Regex("""\b([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
private val htmlEntity = Regex("""&(?:#(\d+)|#[xX]([0-9a-fA-F]+)|([a-zA-Z]+));""")
private val emojiClass = Regex("""\bemoji\b""", RegexOption.IGNORE_CASE)

internal fun serverEmojiImages(html: String): Map<String, String> {
    if (html.isBlank() || !html.contains("emoji", ignoreCase = true)) return emptyMap()
    val images = LinkedHashMap<String, String>()
    emojiTagPattern.findAll(html).forEach { match ->
        val attrs = htmlAttribute.findAll(match.value).associate { attribute ->
            attribute.groupValues[1].lowercase() to attribute.groupValues.drop(2).firstOrNull { it.isNotEmpty() }.orEmpty()
        }
        if (!emojiClass.containsMatchIn(attrs["class"].orEmpty())) return@forEach
        val alias = decodeHtmlEntities(attrs["alt"].orEmpty()).trim()
        val src = decodeHtmlEntities(attrs["src"].orEmpty())
        if (alias.isNotEmpty() && src.isNotEmpty()) images.putIfAbsent(alias, src)
    }
    return images
}

fun String.renderFishPiEmojiShortcodes(emojiImages: Map<String, String> = emptyMap()): String {
    if (indexOf(':') < 0) return this
    val builder = StringBuilder(length)
    val pending = StringBuilder()
    var index = 0
    var inFence = false
    var inInlineCode = false
    fun flushPending() {
        if (pending.isNotEmpty()) {
            var text = EmojiParser.parseToUnicode(pending.toString())
            emojiImages.forEach { (alias, src) ->
                text = text.replace(":$alias:", emojiImageTag(alias, src))
            }
            builder.append(text)
            pending.clear()
        }
    }
    while (index < length) {
        if (startsWith("```", index)) {
            flushPending()
            inFence = !inFence
            builder.append("```")
            index += 3
            continue
        }
        val char = this[index]
        if (!inFence && char == '`') {
            flushPending()
            inInlineCode = !inInlineCode
            builder.append(char)
            index += 1
            continue
        }
        if (inFence || inInlineCode) {
            builder.append(char)
        } else {
            pending.append(char)
        }
        index += 1
    }
    flushPending()
    return builder.toString()
}

private fun emojiImageTag(alias: String, src: String): String {
    val escapedAlias = escapeHtmlAttribute(alias)
    return """<img class="emoji" alt="$escapedAlias" src="${escapeHtmlAttribute(src)}" title="$escapedAlias">"""
}

private fun escapeHtmlAttribute(value: String): String =
    value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

private fun decodeHtmlEntities(value: String): String {
    if (!value.contains('&')) return value
    return htmlEntity.replace(value) { match ->
        val numeric = match.groupValues[1]
        val hex = match.groupValues[2]
        val named = match.groupValues[3]
        when {
            numeric.isNotEmpty() -> codePoint(numeric.toIntOrNull()) ?: match.value
            hex.isNotEmpty() -> codePoint(hex.toIntOrNull(16)) ?: match.value
            else -> when (named.lowercase()) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                else -> match.value
            }
        }
    }
}

private fun codePoint(value: Int?): String? = value?.takeIf { it in 0..0x10FFFF }?.let { String(Character.toChars(it)) }
