package dev.fishpi.mobile.feature.redpacket

data class RedPacketPreviewUiModel(
    val type: String,
    val typeName: String,
    val money: Long,
    val count: Long,
    val got: Long,
    val message: String,
    val summary: String,
    val finished: Boolean,
    val openable: Boolean,
    val needGesture: Boolean,
    val receivers: List<String> = emptyList(),
    val gesture: Int? = null,
)

data class RedPacketGotUiModel(
    val userId: String = "",
    val userName: String,
    val avatar: String,
    val userMoney: Long,
    val time: String,
    val userNickname: String = "",
    val gesture: Int? = null,
    val outcome: String = "",
) {
    val displayName: String get() = when {
        userNickname.isBlank() -> userName
        userName.isBlank() -> userNickname
        else -> "$userNickname($userName)"
    }
}

data class RedPacketResultUiModel(
    val message: String,
    val count: Long,
    val got: Long,
    val senderGesture: Int? = null,
    val who: List<RedPacketGotUiModel>,
    val senderName: String,
    val senderAvatar: String,
    val packetMessage: String,
    val selfUsername: String,
    val finished: Boolean,
    val selfUserId: String = "",
    val senderNickname: String = "",
    val packetType: String = "",
    val senderId: String = "",
) {
    val senderDisplayName: String get() = senderNickname.ifBlank { senderName }
    val luckyIndex: Int? = when (packetType) {
        RedPacketTypeRandom, RedPacketTypeHeartbeat -> who.indices.minWithOrNull(
            compareByDescending<Int> { who[it].userMoney }
                .thenBy { who[it].time.toLongOrNull() ?: Long.MAX_VALUE },
        )
        else -> null
    }
}

data class RedPacketGestureUiModel(
    val value: Int,
    val label: String,
    val emoji: String,
)

val RedPacketGestureOptions = listOf(
    RedPacketGestureUiModel(RedPacketGestureRock, "石头", "✊"),
    RedPacketGestureUiModel(RedPacketGestureScissors, "剪刀", "✌"),
    RedPacketGestureUiModel(RedPacketGesturePaper, "布", "✋"),
)

