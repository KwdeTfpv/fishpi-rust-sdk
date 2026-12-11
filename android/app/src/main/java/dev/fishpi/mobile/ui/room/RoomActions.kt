package dev.fishpi.mobile.ui.room

import dev.fishpi.mobile.ui.kit.KitDropdownItem
import dev.fishpi.mobile.ui.kit.KitDropdownMenu
import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import dev.fishpi.mobile.ui.kit.KitSpacing

@Composable
internal fun RoomActions(
    onlineCount: Int,
    noticeUnread: Long,
    pluginFloatAvailable: Boolean,
    pluginFloatVisible: Boolean,
    onDismiss: () -> Unit,
    onOpenNotice: () -> Unit,
    onOpenOnlineUsers: () -> Unit,
    onRefresh: () -> Unit,
    onReconnect: () -> Unit,
    onOpenBlocked: () -> Unit,
    onOpenFilters: () -> Unit,
    onOpenAppearance: () -> Unit,
    onTogglePluginFloat: () -> Unit,
) {
    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopEnd) {
        Box(Modifier.padding(top = KitSpacing.top, end = KitSpacing.sm)) {
            KitDropdownMenu(expanded = true, onDismissRequest = onDismiss) {
                RoomAction("通知", KitIcons.Notifications, onOpenNotice, noticeUnread.takeIf { it > 0 }?.toString())
                RoomAction("在线用户", KitIcons.People, onOpenOnlineUsers, "$onlineCount 人")
                RoomAction("重连", KitIcons.Refresh, onReconnect)
                RoomAction("刷新", KitIcons.History, onRefresh)
                RoomAction("聊天外观", KitIcons.Palette, onOpenAppearance)
                RoomAction("已屏蔽的消息", KitIcons.VisibilityOff, onOpenBlocked)
                RoomAction("聊天过滤", KitIcons.Settings, onOpenFilters)
                if (pluginFloatAvailable) {
                    RoomAction(
                        if (pluginFloatVisible) "隐藏插件快捷按钮" else "显示插件快捷按钮",
                        KitIcons.Extension,
                        onTogglePluginFloat,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoomAction(label: String, icon: ImageVector, onClick: () -> Unit, detail: String? = null) {
    KitDropdownItem(text = label, onClick = onClick, leadingIcon = icon, detail = detail)
}
