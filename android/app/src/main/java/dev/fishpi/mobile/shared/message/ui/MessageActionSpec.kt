package dev.fishpi.mobile.shared.message.ui

import dev.fishpi.mobile.ui.kit.KitIcons

import dev.fishpi.mobile.shared.message.*
import androidx.compose.ui.graphics.vector.ImageVector
import dev.fishpi.mobile.data.ChatRoomMessage

internal enum class MessageActionGroup { Primary, Media, Extra, Danger }

internal data class MessageActionSpec(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean,
    val danger: Boolean = false,
    val onClick: () -> Unit,
    val confirmText: String? = null,
    val group: MessageActionGroup = MessageActionGroup.Primary,
)


internal fun bubbleMessageActionSpecs(
    message: ChatRoomMessage,
    revoked: Boolean,
    canRevoke: Boolean,
    onCopyContent: () -> Unit,
    onCopyUsername: () -> Unit,
    onQuote: () -> Unit,
    onRepeat: () -> Unit,
    onRevoke: () -> Unit,
    onReactions: (() -> Unit)?,
    onCopyImage: (() -> Unit)? = null,
    onCopyImageLink: (() -> Unit)? = null,
    onFavoriteEmoji: (() -> Unit)? = null,
    extraActions: List<MessageActionSpec> = emptyList(),
): List<MessageActionSpec> = buildList {
    val hasImage = message.allRenderableImageUrls().isNotEmpty()
    val hasContent = message.copyableText().isNotBlank() || hasImage
    add(
        MessageActionSpec(
            label = "复制",
            icon = KitIcons.ContentCopy,
            enabled = hasContent,
            onClick = onCopyContent,
        ),
    )
    add(
        MessageActionSpec(
            label = "引用",
            icon = KitIcons.FormatQuote,
            enabled = message.canQuote(revoked),
            onClick = onQuote,
        ),
    )
    add(
        MessageActionSpec(
            label = "复读",
            icon = KitIcons.Replay,
            enabled = !revoked && hasContent,
            onClick = onRepeat,
        ),
    )
    if (onReactions != null) {
        add(
            MessageActionSpec(
                label = "表情",
                icon = KitIcons.SentimentSatisfied,
                enabled = true,
                onClick = onReactions,
            ),
        )
    }
    add(
        MessageActionSpec(
            label = "用户名",
            icon = KitIcons.Person,
            enabled = message.userName.isNotBlank() || message.displayName.isNotBlank(),
            onClick = onCopyUsername,
        ),
    )
    if (onFavoriteEmoji != null && hasImage) {
        add(
            MessageActionSpec(
                label = "收藏",
                icon = KitIcons.StarOutline,
                enabled = true,
                onClick = onFavoriteEmoji,
                group = MessageActionGroup.Media,
            ),
        )
    }
    if (onCopyImage != null && hasImage) {
        add(
            MessageActionSpec(
                label = "复制图片",
                icon = KitIcons.Image,
                enabled = true,
                onClick = onCopyImage,
                group = MessageActionGroup.Media,
            ),
        )
    }
    if (onCopyImageLink != null && hasImage) {
        add(
            MessageActionSpec(
                label = "复制链接",
                icon = KitIcons.Link,
                enabled = true,
                onClick = onCopyImageLink,
                group = MessageActionGroup.Media,
            ),
        )
    }
    addAll(extraActions)
    if (canRevoke) {
        add(
            MessageActionSpec(
                label = "撤回",
                icon = KitIcons.DeleteOutline,
                enabled = true,
                danger = true,
                onClick = onRevoke,
                confirmText = "撤回后，聊天室中的这条消息会被移除。",
                group = MessageActionGroup.Danger,
            ),
        )
    }
}
