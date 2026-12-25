package dev.fishpi.mobile.data

data class NotificationPrefs(
    val keepAlive: Boolean = false,
    val chatMessages: Boolean = false,
    val chatMentions: Boolean = true,
    val chatKeywordAlerts: Boolean = false,
    val chatKeywords: List<String> = emptyList(),
    val privateMessages: Boolean = true,
    val notices: Boolean = true,
) {
    private val compiledKeywordRegex: List<Regex> by lazy {
        chatKeywords.mapNotNull { raw ->
            val entry = raw.trim()
            if (entry.length >= 2 && entry.startsWith("/") && entry.endsWith("/")) {
                runCatching { Regex(entry.substring(1, entry.length - 1), RegexOption.IGNORE_CASE) }.getOrNull()
            } else {
                null
            }
        }
    }

    private val plainKeywords: List<String> by lazy {
        chatKeywords.mapNotNull { raw ->
            val entry = raw.trim()
            if (entry.isBlank() || (entry.length >= 2 && entry.startsWith("/") && entry.endsWith("/"))) {
                null
            } else {
                entry
            }
        }
    }

    fun matchedChatKeyword(text: String): String? {
        plainKeywords.firstOrNull { text.contains(it, ignoreCase = true) }?.let { return it }
        compiledKeywordRegex.forEach { regex ->
            runCatching { regex.find(text)?.value }.getOrNull()?.let { return it }
        }
        return null
    }
}
