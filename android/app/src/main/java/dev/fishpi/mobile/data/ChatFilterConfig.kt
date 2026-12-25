package dev.fishpi.mobile.data

enum class SwipeQuote { Off, Left, Right }

data class ChatFilterConfig(
    val blockedUsers: List<String> = DefaultBlockedUsers,
    val blockedKeywords: List<String> = emptyList(),
    val blockedPrefixKeywords: List<String> = DefaultBlockedPrefixKeywords,
    val blockedRegex: List<String> = emptyList(),
    val showAvatars: Boolean = true,
    val sendOnEnter: Boolean = true,
    val swipeQuote: SwipeQuote = SwipeQuote.Off,
    val swipeQuoteTriggerDp: Int = 56,
) {
    private val compiledBlockedRegex: List<Regex> by lazy {
        blockedRegex.mapNotNull { source ->
            val pattern = source.trim()
            if (pattern.isBlank()) {
                null
            } else {
                runCatching { Regex(pattern) }.getOrNull()
            }
        }
    }

    fun matchesBlockedRegex(content: String): Boolean =
        compiledBlockedRegex.any { regex ->
            runCatching { regex.containsMatchIn(content) }.getOrDefault(false)
        }

    companion object {
        val DefaultBlockedUsers = listOf("xiaoIce", "sevenSummer", "b", "xds")
        val DefaultBlockedPrefixKeywords = listOf("冰冰", "鸽", "~", "小斗士")
    }
}
