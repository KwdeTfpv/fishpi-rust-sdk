package dev.fishpi.mobile.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import dev.fishpi.mobile.ui.kit.KitTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.data.EmojiGroupView
import dev.fishpi.mobile.feature.chat.render.blockedChatItems
import dev.fishpi.mobile.shared.message.native.MessageActionAnchor
import dev.fishpi.mobile.shared.message.native.NativeMessageList
import dev.fishpi.mobile.ui.kit.*

@Composable
internal fun BlockedMessagesOverlay(
    messages: List<ChatRoomMessage>,
    selfUsername: String,
    showAvatars: Boolean,
    onImageClick: (images: List<String>, index: Int) -> Unit,
    onLinkClick: (String) -> Unit,
    onAvatarClick: (String) -> Unit,
    onAvatarLongPress: (String) -> Unit,
    onRedPacketClick: (ChatRoomMessage) -> Unit,
    onReactionClick: (ChatRoomMessage, String) -> Unit,
    onLongPress: (MessageActionAnchor) -> Unit,
    onDismiss: () -> Unit,
    tools: @Composable () -> Unit = {},
) {
    val rows = remember(messages) { blockedChatItems(messages) }
    KitPageColumn(background = Kit.colors.bg) {
        KitTopBar("已屏蔽消息", onBack = onDismiss)
        if (rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { KitEmpty("暂无被屏蔽消息") }
        } else {
            Text(
                "${messages.size} 条消息被当前规则隐藏",
                Modifier.padding(start = Kit.sizes.page, end = Kit.sizes.page, bottom = Kit.sizes.item),
                color = Kit.colors.muted,
                style = MaterialTheme.typography.bodySmall,
            )
            NativeMessageList(
                items = rows, selfUsername = selfUsername, showAvatars = showAvatars,
                scrollToBottomRequest = 0, allowScrollToBottom = false, redPacketJumpTargetId = null,
                drawBackground = false, onLoadMore = {}, onNearBottomChanged = {}, onImageClick = onImageClick,
                onLinkClick = onLinkClick, onLongPress = onLongPress, onAvatarClick = onAvatarClick,
                onAvatarLongPress = onAvatarLongPress, onRedPacketClick = onRedPacketClick,
                onReactionClick = onReactionClick, modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
            )
        }
        tools()
    }
}

@Composable
internal fun FavoriteEmojiSelectorSheet(
    url: String,
    groups: List<EmojiGroupView>,
    isLoading: Boolean,
    onGroupSelected: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(url) { mutableStateOf("") }
    KitPageColumn(background = Kit.colors.bg) {
        KitTopBar("收藏表情", onBack = onDismiss)
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
            item { KitTextField(name, { name = it.take(32) }, modifier = Modifier.fillMaxWidth(), enabled = !isLoading, label = "表情名称", singleLine = true) }
            item { KitSectionHeader(if (isLoading) "正在收藏…" else "选择分组") }
            if (groups.isEmpty()) item { KitEmpty("暂无表情分组") }
            items(groups) { group ->
                KitActionRow(null, group.name, onClick = {
                    onGroupSelected(group.id, name.trim().ifBlank { group.name })
                    onDismiss()
                }, enabled = !isLoading, showDivider = false)
            }
        }
    }
}
