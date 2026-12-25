package dev.fishpi.mobile.utils

internal fun attachmentPlaceholder(index: Int): String = "[图$index]"

internal class DraftEdit(before: String, after: String) {
    private val start = before.commonPrefixWith(after).length
    private val delta = after.length - before.length
    private val oldEnd = before.length - minOf(
        before.length - start, after.length - start, before.commonSuffixWith(after).length,
    )

    fun move(offset: Int, length: Int): Int = when {
        offset < 0 -> -1
        offset + length <= start -> offset
        offset >= oldEnd -> offset + delta
        else -> -1
    }
}
