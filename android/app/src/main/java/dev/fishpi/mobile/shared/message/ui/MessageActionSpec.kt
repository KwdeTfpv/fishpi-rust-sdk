package dev.fishpi.mobile.shared.message.ui

import dev.fishpi.mobile.ui.kit.KitIcons

import dev.fishpi.mobile.shared.message.*
import androidx.compose.ui.graphics.vector.ImageVector
import dev.fishpi.mobile.data.ChatRoomMessage

internal data class MessageActionSpec(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean,
    val danger: Boolean = false,
    val onClick: () -> Unit,
)


internal fun bubbleMessageActionSpecs(
    message: ChatRoomMessage,
    revoked: Boolean,
    canRevoke: Boolean,
    onCopyContent: () -> Unit,
    onCopyUsername: () -> Unit,
    onMentionUser: (() -> Unit)?,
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
    if (onCopyImage != null && hasImage) {
        add(
            MessageActionSpec(
                label = "复制图片",
                icon = KitIcons.Image,
                enabled = true,
                onClick = onCopyImage,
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
            ),
        )
    }
    add(
        MessageActionSpec(
            label = "引用",
            icon = KitIcons.FormatQuote,
            enabled = message.canQuote(revoked),
            onClick = onQuote,
        ),
    )
    if (onMentionUser != null) {
        add(
            MessageActionSpec(
                label = "@TA",
                icon = KitIcons.AlternateEmail,
                enabled = message.userName.isNotBlank(),
                onClick = onMentionUser,
            ),
        )
    }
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
    if (canRevoke) {
        add(
            MessageActionSpec(
                label = "撤回",
                icon = KitIcons.DeleteOutline,
                enabled = true,
                danger = true,
                onClick = onRevoke,
            ),
        )
    }
    if (onFavoriteEmoji != null && hasImage) {
        add(
            MessageActionSpec(
                label = "收藏",
                icon = KitIcons.StarOutline,
                enabled = true,
                onClick = onFavoriteEmoji,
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
    addAll(extraActions)
}

