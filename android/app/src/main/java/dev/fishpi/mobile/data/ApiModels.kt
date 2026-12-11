package dev.fishpi.mobile.data

data class AtUserCandidate(
    val userName: String,
    val avatarUrl: String = "",
    val nickname: String = "",
)

data class FishPiUser(
    val userId: String = "",
    val userName: String,
    val userNickname: String,
    val userAvatarUrl: String,
    val cardBg: String = "",
    val role: String,
    val userNo: String = "",
    val intro: String = "",
    val city: String = "",
    val url: String = "",
    val points: Long = 0,
    val following: Long = 0,
    val follower: Long = 0,
    val onlineMinutes: Long = 0,
    val canFollow: String = "",
    val canRevokeOthers: Boolean = false,
) {
    val displayName: String
        get() = userNickname.ifBlank { userName }
}

enum class ChatContentKind(val wire: String) {
    Markdown("markdown"),
    RedPacket("redPacket"),
    Music("music"),
    Weather("weather"),
    Barrage("barrage"),
    System("system"),
    ;

    companion object {
        fun fromWire(value: String): ChatContentKind =
            values().firstOrNull { it.wire.equals(value, ignoreCase = true) } ?: Markdown
    }
}

enum class ChatMediaKind(val wire: String) {
    Image("image"),
    Video("video"),
    Link("link"),
    ;

    companion object {
        fun fromWire(value: String): ChatMediaKind =
            values().firstOrNull { it.wire.equals(value, ignoreCase = true) } ?: Link
    }
}

data class ChatMedia(
    val kind: ChatMediaKind,
    val url: String,
)

data class ChatAppearanceSnapshot(
    val bubbleId: String = "classic",
    val frameId: String = "none",
    val version: Int = 1,
    val bubbleRevision: Long? = null,
    val bubbleStyleJson: String? = null,
)

data class ChatRoomMessage(
    val oId: String,
    val userName: String,
    val userNickname: String = "",
    val userAvatarURL: String = "",
    val content: String,
    val contentKind: ChatContentKind = ChatContentKind.Markdown,
    val media: List<ChatMedia> = emptyList(),
    val time: String,
    val schema: Int = 2,
    val client: String = "",
    val barragerColor: String = "",
    val reactionSummary: List<ReactionSummaryItem> = emptyList(),
    val currentUserReaction: String = "",
    val redPacket: RedPacketPreview? = null,
    val music: MusicPreview? = null,
    val appearance: ChatAppearanceSnapshot? = null,
    val authorId: String = "",
    val unavailable: Boolean = false,
    val reactionsUnavailable: Boolean = false,
) {
    fun mediaUrls(kind: ChatMediaKind): List<String> =
        media.filter { it.kind == kind }.map { it.url }

    val isBarrager: Boolean
        get() = contentKind == ChatContentKind.Barrage

    val displayName: String
        get() = userNickname.ifBlank { userName }

    val authorLabel: String
        get() {
            val nickname = userNickname.trim()
            val username = userName.trim()
            return when {
                nickname.isBlank() -> username
                username.isBlank() -> nickname
                nickname.equals(username, ignoreCase = true) -> nickname
                else -> "$nickname($username)"
            }
        }

    fun toPluginJson(eventType: String, revoked: Boolean = false): org.json.JSONObject = org.json.JSONObject().apply {
        put("oId", oId)
        put("userName", userName)
        put("userNickname", userNickname)
        put("content", content)
        put("contentKind", contentKind.wire)
        put("time", time)
        put("eventType", eventType)
        put("revoked", revoked || unavailable)
    }
}

data class MusicPreview(
    val coverUrl: String = "",
    val source: String = "",
    val title: String = "",
    val from: String = "",
)

data class RedPacketPreview(
    val oId: String = "",
    val type: String,
    val typeName: String,
    val money: Long,
    val count: Long,
    val got: Long,
    val message: String,
    val summary: String = "",
    val finished: Boolean,
    val openable: Boolean,
    val needGesture: Boolean,
    val receivers: List<String> = emptyList(),
    val gesture: Int? = null,
    val who: List<RedPacketGot> = emptyList(),
)

data class RedPacketOpenResult(
    val message: String,
    val count: Long,
    val got: Long,
    val senderGesture: Int? = null,
    val who: List<RedPacketGot>,
    val senderName: String = "",
    val senderAvatar: String = "",
    val claimStatus: String = "",
    val senderNickname: String = "",
    val packetType: String = "",
    val senderId: String = "",
)

data class RedPacketStatusUpdate(
    val messageId: String,
    val count: Long,
    val got: Long,
    val whoGive: String,
)

data class RedPacketGot(
    val userId: String = "",
    val userName: String,
    val avatar: String,
    val userMoney: Long,
    val time: String,
    val userNickname: String = "",
    val gesture: Int? = null,
    val outcome: String = "",
)

data class ReactionSummaryItem(
    val value: String,
    val emoji: String,
    val count: Long,
    val selected: Boolean,
)

data class ChatReactionUpdate(
    val messageId: String,
    val summary: List<ReactionSummaryItem>,
    val actorReaction: String,
    val actorUserId: String = "",
    val targetType: String = "",
    val groupType: String = "",
    val dataJson: String = "",
)

data class UploadedChatFile(
    val filename: String,
    val url: String,
    val markdown: String,
    val type: String = "image",
)

data class EmojiGroupView(
    val id: String,
    val name: String,
    val isDefault: Boolean,
    val sort: Long = Long.MAX_VALUE,
)

data class EmojiItemView(
    val id: String,
    val emojiId: String,
    val groupId: String,
    val name: String,
    val url: String,
    val sort: Long = Long.MAX_VALUE,
)

data class MedalView(
    val id: String,
    val name: String,
    val text: String,
    val imageUrl: String,
    val backColor: String,
    val fontColor: String,
    val type: String = "",
    val description: String = "",
    val rawAttr: String = "",
)
