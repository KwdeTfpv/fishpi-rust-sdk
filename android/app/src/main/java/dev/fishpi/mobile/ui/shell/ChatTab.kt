package dev.fishpi.mobile.ui.shell

import dev.fishpi.mobile.ui.bottomBarContentPadding
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitBadge

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.domain.privatechat.InboxState
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitIconTile
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.privatechat.PrivateSessionRow
import dev.fishpi.mobile.ui.kit.KitSkeletonList

@Composable
internal fun ChatTab(
    chat: HomeChat,
    inbox: InboxState,
    noticeUnread: Long,
    onNotices: () -> Unit,
    onRoom: () -> Unit,
    onOpenPeer: (String) -> Unit,
    onRefresh: () -> Unit,
    onMore: () -> Unit,
) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        val list = rememberLazyListState()
        dev.fishpi.mobile.ui.kit.KitListPaging(list, inbox.canPage, inbox.page, onMore)
        KitTopBar("聊天", actions = { NoticeAction(noticeUnread, onNotices) })
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
            start = Kit.sizes.page,
            end = Kit.sizes.page,
            top = KitSpacing.sm,
            bottom = KitSpacing.sm + bottomBarContentPadding(),
        ),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            item(key = "room") { ChatRoomRow(chat, onRoom) }
            if (inbox.loading && inbox.rows.isEmpty()) item(key = "loading") {
                KitSkeletonList(rows = 3, avatar = false)
            }
            inbox.error?.let { error -> item(key = "error") {
                Row(Modifier.fillMaxWidth().padding(vertical = KitSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    Text(error, Modifier.weight(1f), color = Kit.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    KitIconAction(KitIcons.Refresh, "重试", onClick = onRefresh)
                }
            } }
            item(key = "private-header") {
                KitHairline()
                Row(
                    Modifier.fillMaxWidth().padding(top = KitSpacing.md, bottom = KitSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs),
                ) {
                    Icon(KitIcons.ChatBubbleOutline, contentDescription = null, tint = Kit.colors.muted, modifier = Modifier.size(16.dp))
                    Text("私信", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                    if (inbox.rows.isNotEmpty()) {
                        Text(inbox.rows.size.toString(), style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                    }
                }
            }
            itemsIndexed(inbox.rows, key = { _, row -> row.key }) { index, row ->
                PrivateSessionRow(row, showDivider = index < inbox.rows.lastIndex) { onOpenPeer(row.peer) }
            }
            if (inbox.paging) item { KitSkeletonList(rows = 1, avatar = true) }
            inbox.pageError?.let { error -> item { dev.fishpi.mobile.ui.privatechat.PrivateHint(error, "重试", onMore) } }
            if (inbox.rows.isEmpty() && !inbox.loading && inbox.error == null) item(key = "empty") {
                KitEmpty("还没有私信", "在聊天室或用户资料页发起私信。")
            }
        }
    }
}

@Composable
private fun ChatRoomRow(chat: HomeChat, onOpen: () -> Unit) {
    val c = Kit.colors
    val subtitle = if (chat.topic.isNotBlank()) "话题 · ${chat.topic}" else chat.preview
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = "进入聊天室", onClick = onOpen)
            .padding(vertical = KitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
    ) {
        KitIconTile(KitIcons.Chat, tint = c.accent, size = 40.dp, contentDescription = "聊天室")
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "聊天室",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = c.text,
                    maxLines = 1,
                )
                if (chat.unread > 0) {
                    KitBadge(if (chat.unread > 99) "99+" else chat.unread.toString(), c.accent, filled = true)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(6.dp).background(if (chat.connected) c.success else c.muted, CircleShape))
                Text(
                    if (chat.connected) "已连接 · ${chat.online} 人在线" else "未连接",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.muted,
                    maxLines = 1,
                )
            }
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = c.muted, modifier = Modifier.size(18.dp))
    }
}
