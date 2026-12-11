package dev.fishpi.mobile.utils

internal fun appendDraftBlock(current: String, addition: String): String {
    val text = addition.trim()
    if (text.isBlank()) return current
    return if (current.isBlank()) text else current.trimEnd() + "\n" + text
}

