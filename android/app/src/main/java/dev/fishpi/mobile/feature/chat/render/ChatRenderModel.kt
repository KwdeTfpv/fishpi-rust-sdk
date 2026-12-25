package dev.fishpi.mobile.feature.chat.render

import dev.fishpi.mobile.data.ChatFilterConfig
import dev.fishpi.mobile.data.ChatAppearanceSnapshot
import dev.fishpi.mobile.data.ChatContentKind
import dev.fishpi.mobile.data.ChatMediaKind
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.shared.message.blocksChatMessage
import dev.fishpi.mobile.shared.message.ChatListItem
import dev.fishpi.mobile.shared.message.ChatMessageRenderHints
import dev.fishpi.mobile.shared.message.RepeatStackInfo
import dev.fishpi.mobile.shared.message.allRenderableImageUrls
import dev.fishpi.mobile.shared.message.messageTimeSeparator
import dev.fishpi.mobile.shared.message.renderSource
import dev.fishpi.mobile.shared.message.toRenderHints
import dev.fishpi.mobile.utils.isDirectVideoUrl

internal data class ChatRenderModel(
    val visibleItems: List<ChatListItem> = emptyList(),
    val itemEndMessageIndexes: List<Int> = emptyList(),
    val visibleMessages: List<ChatRoomMessage> = emptyList(),
    val blockedMessages: List<ChatRoomMessage> = emptyList(),
    val historyRevision: Long = 0L,
) {
    fun representativeId(id: String): String? {
        val index = visibleMessages.indexOfFirst { it.oId == id }
        if (index < 0) return null
        return visibleItems.getOrNull(itemEndMessageIndexes.indexOfFirst { it >= index })?.message?.oId
    }
}

private const val RecentMessageCount = 180

internal class ChatRenderModelReducer {
    private val renderHintCache = LinkedHashMap<String, ChatMessageRenderHints>()
    private val listItemCache = LinkedHashMap<String, ChatListItem>()

    internal fun buildBlockedItems(messages: List<ChatRoomMessage>): List<ChatListItem> =
        if (messages.isEmpty()) emptyList() else buildVisibleItems(messages, emptyMap()).first

    fun recompute(
        messages: List<ChatRoomMessage>,
        filters: ChatFilterConfig,
        echoKeys: Map<String, String>,
        historyRevision: Long,
    ): ChatRenderModel {
        val blocked = ArrayList<ChatRoomMessage>()
        val visible = ArrayList<ChatRoomMessage>(messages.size)
        messages.forEach { message ->
            if (filters.blocksChatMessage(message)) {
                blocked.add(message)
            } else {
                visible.add(message)
            }
        }
        val (items, itemEndMessageIndexes) = buildVisibleItems(visible, echoKeys)
        renderHintCache.retainRecentRenderHints(visible)
        return ChatRenderModel(
            historyRevision = historyRevision,
            visibleItems = items,
            itemEndMessageIndexes = itemEndMessageIndexes,
            visibleMessages = visible,
            blockedMessages = blocked,
        )
    }

    private fun buildVisibleItems(
        visibleMessages: List<ChatRoomMessage>,
        echoKeys: Map<String, String>,
    ): Pair<List<ChatListItem>, List<Int>> {
        val items = ArrayList<ChatListItem>()
        val ends = ArrayList<Int>()
        val activeKeys = HashSet<String>()
        var start = 0
        while (start < visibleMessages.size) {
            val message = visibleMessages[start]
            var end = start + 1
            if (shouldStack(message)) {
                val key = message.repeatStackKey()
                while (end < visibleMessages.size && shouldStack(visibleMessages[end]) &&
                    visibleMessages[end].repeatStackKey() == key
                ) end++
            }
            val previous = visibleMessages.getOrNull(start - 1)
            val echoKey = echoKeys[message.oId].orEmpty()
            val hintKey = message.renderHintCacheKey()
            val previousKey = previous?.renderHintCacheKey().orEmpty()
            val itemKey = "$previousKey->$hintKey-$echoKey-${end - start}-${message.appearance.cacheSignature()}"
            if (end > visibleMessages.size - RecentMessageCount) activeKeys.add(itemKey)
            items.add(listItemCache.getOrPut(itemKey) {
                buildOneItem(visibleMessages.subList(start, end), previous, hintKey, echoKey)
            })
            ends.add(end - 1)
            start = end
        }
        listItemCache.keys.retainAll(activeKeys)
        return items to ends
    }

    private fun buildOneItem(
        groupMessages: List<ChatRoomMessage>,
        previousMsg: ChatRoomMessage?,
        hintKey: String,
        echoKey: String,
    ): ChatListItem {
        val message = groupMessages.first()
        val repeatStack = if (groupMessages.size > 1) {
            val participants = groupMessages
                .asSequence()
                .map { it.userName.trim() to it.userAvatarURL }
                .filter { (username, _) -> username.isNotBlank() }
                .toList()
            RepeatStackInfo(
                count = groupMessages.size,
                participantUsernames = participants.map { it.first },
                participantAvatars = participants.map { it.second },
            )
        } else null

        return ChatListItem(
            message = message,
            separator = if (repeatStack != null) null else messageTimeSeparator(previousMsg, message),
            renderHints = renderHintCache.getOrPut(hintKey) { message.toRenderHints() },
            repeatStack = repeatStack,
            echoKey = echoKey,
        )
    }
}

private fun shouldStack(message: ChatRoomMessage): Boolean =
    message.contentKind != ChatContentKind.System &&
        message.contentKind != ChatContentKind.Barrage &&
        message.contentKind != ChatContentKind.RedPacket &&
        message.redPacket == null

private val StackFieldSeparator = Char(0x1E).toString()
private val StackMediaSeparator = Char(0x1F).toString()

private fun ChatRoomMessage.repeatStackKey(): String {
    val mediaKey = (allRenderableImageUrls() + mediaUrls(ChatMediaKind.Link).filter { it.isDirectVideoUrl() })
        .distinct()
        .joinToString(StackMediaSeparator)
    return listOf(content, mediaKey).joinToString(StackFieldSeparator)
}

private fun ChatRoomMessage.renderHintCacheKey(): String {
    val redPacketKey = redPacket?.let { packet ->
        listOf(
            packet.type,
            packet.money.toString(),
            packet.count.toString(),
            packet.got.toString(),
            packet.finished.toString(),
            packet.openable.toString(),
            packet.needGesture.toString(),
            packet.message,
        ).joinToString(":")
    }.orEmpty()
    return listOf(
        stableMessageIdentity(),
        contentKind.wire,
        schema.toString(),
        userAvatarURL,
        client,
        time,
        barragerColor,
        renderSource.hashCode().toString(),
        media.hashCode().toString(),
        music.hashCode().toString(),
        reactionSummary.hashCode().toString(),
        currentUserReaction,
        redPacketKey,
    ).joinToString("|")
}

private fun ChatRoomMessage.stableMessageIdentity(): String =
    oId.ifBlank { "$time:${displayName}:$content" }

private fun LinkedHashMap<String, ChatMessageRenderHints>.retainRecentRenderHints(
    visibleMessages: List<ChatRoomMessage>,
) {
    val activeKeys = visibleMessages.takeLast(RecentMessageCount).mapTo(HashSet()) { it.renderHintCacheKey() }
    keys.retainAll(activeKeys)
}

private fun ChatAppearanceSnapshot?.cacheSignature(): String =
    this?.let {
        "${it.bubbleId}:${it.frameId}:${it.version}:${it.bubbleRevision ?: -1}:${it.bubbleStyleJson.orEmpty().hashCode()}"
    } ?: "none"

internal fun blockedChatItems(messages: List<ChatRoomMessage>): List<ChatListItem> =
    ChatRenderModelReducer().buildBlockedItems(messages)
