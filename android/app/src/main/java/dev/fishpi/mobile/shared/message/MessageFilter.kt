package dev.fishpi.mobile.shared.message

import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.data.ChatFilterConfig
import dev.fishpi.mobile.utils.toPlainMessageText

internal fun ChatFilterConfig.blocksChatMessage(message: ChatRoomMessage): Boolean =
    runCatching { blocksChatMessageInternal(message) }.getOrDefault(false)

private fun ChatFilterConfig.blocksChatMessageInternal(message: ChatRoomMessage): Boolean {
    val sender = message.userName.trim()
    val author = message.displayName.trim()
    blockedUsers.forEach { item ->
        val blocked = item.trim()
        if (blocked.isNotBlank() &&
            (sender.equals(blocked, ignoreCase = true) || author.equals(blocked, ignoreCase = true))
        ) {
            return true
        }
    }

    val plainText = message.renderSource.toPlainMessageText()
    val content = plainText.lowercase()
    blockedKeywords.forEach { item ->
        val keyword = item.trim().lowercase()
        if (keyword.isNotBlank() && content.contains(keyword)) {
            return true
        }
    }

    blockedPrefixKeywords.forEach { item ->
        val prefix = item.trim().lowercase()
        if (prefix.isNotBlank() && content.startsWith(prefix)) {
            return true
        }
    }

    if (matchesBlockedRegex(plainText)) {
        return true
    }

    return false
}
