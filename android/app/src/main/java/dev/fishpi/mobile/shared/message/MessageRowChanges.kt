package dev.fishpi.mobile.shared.message

internal data class MessageRowChange(val bits: Int) {
    operator fun contains(flag: Int) = bits and flag != 0
    companion object {
        const val Appearance = 1
        const val Avatar = 2
        const val Reactions = 4
        const val Meta = 8
        const val Repeat = 16
        const val Separator = 32
        const val Body = 64
        fun between(previous: ChatListItem, next: ChatListItem): MessageRowChange? {
            val a = previous.message
            val b = next.message
            if (previous.stableNativeKey() != next.stableNativeKey() || a.userName != b.userName || a.contentKind != b.contentKind) return null
            var bits = 0
            if (a.appearance != b.appearance) bits = bits or Appearance
            if (a.userAvatarURL != b.userAvatarURL || a.userNickname != b.userNickname || previous.renderHints.avatarModel != next.renderHints.avatarModel) bits = bits or Avatar
            if (a.reactionSummary != b.reactionSummary || a.currentUserReaction != b.currentUserReaction) bits = bits or Reactions
            if (previous.renderHints.timeLabel != next.renderHints.timeLabel || previous.renderHints.clientLabel != next.renderHints.clientLabel) bits = bits or Meta
            if (previous.repeatStack != next.repeatStack) bits = bits or Repeat
            if (previous.separator != next.separator) bits = bits or Separator
            val old = previous.renderHints
            val new = next.renderHints
            if (previous.revoked != next.revoked || a.content != b.content || a.music != b.music || a.redPacket != b.redPacket || a.media != b.media ||
                old.markdownContent != new.markdownContent || old.imageTokens != new.imageTokens || old.attachmentLinks != new.attachmentLinks ||
                old.sharedArticle != new.sharedArticle || old.videoLinks != new.videoLinks || old.plainFallback != new.plainFallback || old.isMediaOnly != new.isMediaOnly) bits = bits or Body
            return MessageRowChange(bits)
        }
    }
}

internal enum class MessageUpdateKind { Full, AppearanceOnly, ReactionsOnly, AvatarOnly }

internal object MessageUpdatePlanner {
    fun plan(previous: ChatListItem?, next: ChatListItem, sameContext: Boolean): MessageUpdateKind {
        if (previous == null || !sameContext) return MessageUpdateKind.Full
        return when (MessageRowChange.between(previous, next)?.bits) {
            MessageRowChange.Appearance -> MessageUpdateKind.AppearanceOnly
            MessageRowChange.Avatar -> MessageUpdateKind.AvatarOnly
            MessageRowChange.Reactions -> MessageUpdateKind.ReactionsOnly
            else -> MessageUpdateKind.Full
        }
    }
}

internal fun ChatListItem.stableNativeKey(): String = echoKey.ifBlank {
    message.oId.ifBlank { "${message.time}:${message.userName}:${message.content}" }
}
