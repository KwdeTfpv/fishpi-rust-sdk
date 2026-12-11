package dev.fishpi.mobile.ui.room

import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitSurface

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.feature.chat.model.ChatConnectionStatus
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitCountBadge
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitSpacing

internal val RoomHeaderHeight = 58.dp

@Composable
internal fun RoomHeader(
    nodeName: String,
    statusText: String,
    status: ChatConnectionStatus,
    privateUnread: Long,
    noticeUnread: Long,
    onBack: () -> Unit,
    onReconnect: () -> Unit,
    onOpenPrivate: () -> Unit,
    onOpenMore: () -> Unit,
) {
    val colors = Kit.colors
    val title = nodeName.trim().takeUnless { it.isEmpty() || it == "暂无" } ?: "聊天室"
    val (fallbackStatus, statusColor) = when (status) {
        ChatConnectionStatus.Connected -> "已连接" to colors.success
        ChatConnectionStatus.Connecting -> "连接中" to colors.muted
        ChatConnectionStatus.Reconnecting -> "重连中" to colors.muted
        ChatConnectionStatus.Disconnected -> "未连接" to colors.muted
        ChatConnectionStatus.Failed -> "连接失败" to colors.danger
    }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = RoomHeaderHeight).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        KitIconAction(KitIcons.ChevronLeft, "返回", onBack)
        Column(
            modifier = Modifier.weight(1f).heightIn(min = KitSpacing.touch)
                .clip(RoundedCornerShape(Kit.sizes.field))
                .clickable(role = Role.Button, onClickLabel = "重连聊天室", onClick = onReconnect)
                .padding(horizontal = KitSpacing.xs, vertical = 2.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                title,
                modifier = Modifier.semantics { heading() },
                color = colors.text,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Box(Modifier.size(6.dp).background(statusColor, CircleShape))
                Text(
                    statusText.trim().ifEmpty { fallbackStatus },
                    color = colors.muted,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box {
            KitIconAction(KitIcons.Forum, "私信", onOpenPrivate)
            KitCountBadge(privateUnread, Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp))
        }
        Box {
            KitIconAction(KitIcons.MoreHoriz, "更多聊天室操作", onOpenMore)
            KitCountBadge(noticeUnread, Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp))
        }
    }
}

@Composable
internal fun RoomContextStrip(
    topic: String,
    onlineCount: Int,
    onQuoteTopic: () -> Unit,
    onOpenOnlineUsers: () -> Unit,
) {
    val colors = Kit.colors
    val title = topic.trim().takeUnless { it.isEmpty() || it == "暂无" }
    Row(
        modifier = Modifier.fillMaxWidth()
            .clickable(enabled = title != null, role = Role.Button, onClickLabel = "引用话题", onClick = onQuoteTopic)
            .padding(horizontal = KitSpacing.md, vertical = KitSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        Icon(KitIcons.Tag, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.muted)
        Text(
            title ?: "暂无话题",
            Modifier.weight(1f),
            color = if (title == null) colors.muted else colors.text,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(role = Role.Button, onClickLabel = "查看在线成员", onClick = onOpenOnlineUsers)
                .padding(horizontal = KitSpacing.xs, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(5.dp).background(colors.success, CircleShape))
            Text("$onlineCount 在线", style = MaterialTheme.typography.labelSmall, color = colors.muted, maxLines = 1)
        }
    }
    KitHairline()
}

@Composable
private fun RoomUnreadBadge(count: Long) {
    KitCountBadge(count)
}
