package dev.fishpi.mobile.shared.message

internal enum class MessageUpdateKind { Full, AppearanceOnly, ReactionsOnly, AvatarOnly, RepeatOnly, SeparatorOnly, MetaOnly }

internal object MessageUpdatePlanner {
    fun plan(previous: ChatListItem?, next: ChatListItem, sameContext: Boolean): MessageUpdateKind {
        if (previous == null || !sameContext) return MessageUpdateKind.Full
        if (previous.revoked != next.revoked || previous.stableNativeKey() != next.stableNativeKey()) return MessageUpdateKind.Full
        val a = previous.message
        val b = next.message
        val old = previous.renderHints
        val new = next.renderHints
        val (kind, updated) = when {
            a.appearance != b.appearance -> MessageUpdateKind.AppearanceOnly to previous.copy(message = a.copy(appearance = b.appearance))
            a.userAvatarURL != b.userAvatarURL || a.userNickname != b.userNickname || old.avatarModel != new.avatarModel ->
                MessageUpdateKind.AvatarOnly to previous.copy(
                    message = a.copy(userAvatarURL = b.userAvatarURL, userNickname = b.userNickname),
                    renderHints = old.copy(avatarModel = new.avatarModel),
                )
            a.reactionSummary != b.reactionSummary || a.currentUserReaction != b.currentUserReaction ->
                MessageUpdateKind.ReactionsOnly to previous.copy(
                    message = a.copy(reactionSummary = b.reactionSummary, currentUserReaction = b.currentUserReaction),
                )
            previous.repeatStack != next.repeatStack -> MessageUpdateKind.RepeatOnly to previous.copy(repeatStack = next.repeatStack)
            previous.separator != next.separator -> MessageUpdateKind.SeparatorOnly to previous.copy(separator = next.separator)
            old.timeLabel != new.timeLabel || old.clientLabel != new.clientLabel -> MessageUpdateKind.MetaOnly to previous.copy(
                message = a.copy(time = b.time, client = b.client),
                renderHints = old.copy(timeLabel = new.timeLabel, clientLabel = new.clientLabel),
            )
            else -> return MessageUpdateKind.Full
        }
        return if (updated == next) kind else MessageUpdateKind.Full
    }
}

internal fun ChatListItem.stableNativeKey(): String = echoKey.ifBlank {
    message.oId.ifBlank { "${message.time}:${message.userName}:${message.content}" }
}
