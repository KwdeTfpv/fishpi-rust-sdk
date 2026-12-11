package dev.fishpi.mobile.compat.room

import dev.fishpi.mobile.ui.kit.KitSurface

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitActionRow
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.room.RoomHeaderHeight

@Composable
internal fun RoomActionsOverlay(
    onlineCount: Int,
    noticeUnread: Long,
    pluginFloatAvailable: Boolean,
    pluginFloatVisible: Boolean,
    onDismiss: () -> Unit,
    onOpenNotice: () -> Unit,
    onOpenOnlineUsers: () -> Unit,
    onReconnect: () -> Unit,
    onOpenBlocked: () -> Unit,
    onOpenFilters: () -> Unit,
    onOpenAppearance: () -> Unit,
    onTogglePluginFloat: () -> Unit,
) {
    val colors = Kit.colors
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.matchParentSize()
                .background(Color.Black.copy(alpha = 0.16f))
                .clickable(role = Role.Button, onClickLabel = "关闭更多聊天室操作", onClick = onDismiss),
        )
        val rows: @Composable ColumnScope.() -> Unit = {
            KitActionRow(KitIcons.Notifications, "通知", noticeUnread.takeIf { it > 0 }?.let { if (it > 99) "99+" else it.toString() }, onOpenNotice)
            KitActionRow(KitIcons.People, "在线用户", "$onlineCount 人", onOpenOnlineUsers)
            KitActionRow(KitIcons.Refresh, "重连", null, onReconnect)
            KitActionRow(KitIcons.Palette, "聊天外观", null, onOpenAppearance)
            KitActionRow(KitIcons.VisibilityOff, "已屏蔽的消息", null, onOpenBlocked)
            KitActionRow(KitIcons.Settings, "聊天过滤", null, onOpenFilters, showDivider = !pluginFloatAvailable)
            if (pluginFloatAvailable) {
                KitActionRow(
                    KitIcons.Extension,
                    if (pluginFloatVisible) "隐藏插件快捷按钮" else "显示插件快捷按钮",
                    null,
                    onTogglePluginFloat,
                    showDivider = false,
                )
            }
        }
        val panelModifier = Modifier.align(Alignment.TopEnd)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(top = RoomHeaderHeight + 4.dp, end = 10.dp)
            .width(300.dp)
        KitSurface(
            modifier = panelModifier,
            shape = RoundedCornerShape(22.dp),
            color = colors.surface,
            contentColor = colors.text,
            shadowElevation = 18.dp,
        ) {
            Column(Modifier.padding(KitSpacing.sm), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs), content = rows)
        }
    }
}
