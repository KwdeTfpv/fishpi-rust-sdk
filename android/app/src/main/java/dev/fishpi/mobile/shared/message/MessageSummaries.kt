package dev.fishpi.mobile.shared.message

import android.text.Html
import dev.fishpi.mobile.utils.PlainUrlRegex
import dev.fishpi.mobile.utils.WhitespaceRegex
import dev.fishpi.mobile.utils.toPlainMessageText

private val SummaryLinkRegex = Regex("""\[([^\]]*)]\([^)]*\)""")

internal fun String.toPlainSummary(fromHtml: Boolean = false): String = if (fromHtml) {
    Html.fromHtml(this, Html.FROM_HTML_MODE_LEGACY).toString().replace(WhitespaceRegex, " ").trim()
} else {
    lineSequence()
        .filterNot { it.trimStart().startsWith(">") }
        .joinToString("\n")
        .toPlainMessageText()
        .replace(SummaryLinkRegex) { it.groupValues.getOrNull(1).orEmpty() }
        .replace(PlainUrlRegex, "[链接]")
        .replace(WhitespaceRegex, " ")
        .trim()
}
