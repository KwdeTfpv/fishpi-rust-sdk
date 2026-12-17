package dev.fishpi.mobile.ui.shell

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import dev.fishpi.mobile.FishPiTheme
import dev.fishpi.mobile.ui.kit.KitSpacing
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.border
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.nav.Destination

@Composable
internal fun NoticeAction(unread: Long, open: () -> Unit) {
    Box(
        Modifier
            .size(42.dp)
            .semantics { contentDescription = if (unread > 0) "通知，$unread 条未读" else "通知" },
    ) {
        dev.fishpi.mobile.ui.kit.KitIconTile(
            KitIcons.Notifications,
            Kit.colors.accent,
            size = 42.dp,
            shape = RoundedCornerShape(minOf(Kit.sizes.selector, 13.dp)),
            filled = unread > 0,
            contentDescription = null,
            onClick = open,
        )
        if (unread > 0) {
            Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp)) {
                dev.fishpi.mobile.ui.kit.KitBadge(if (unread > 99) "99+" else unread.toString(), Kit.colors.accent, filled = true)
            }
        }
    }
}

private data class RootItem(val label: String, val icon: ImageVector, val destination: Destination)

private val roots = listOf(
    RootItem("首页", KitIcons.Home, Destination.Home),
    RootItem("帖子", KitIcons.Newspaper, Destination.Articles),
    RootItem("聊天", KitIcons.Chat, Destination.Chats),
    RootItem("我的", KitIcons.Person, Destination.Me),
)

@Composable
internal fun RootBar(selected: Destination, onSelect: (Destination) -> Unit) {
    val shape = RoundedCornerShape(minOf(Kit.sizes.selector, 24.dp))
    val elevation = if (Kit.sizes.selector < 24.dp) 6.dp else 18.dp
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        val content: @Composable () -> Unit = {
            Row(
                Modifier.height(62.dp).padding(horizontal = 6.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                roots.forEach { item -> RootControl(item, selected, onSelect, Modifier.width(56.dp)) }
            }
        }
        val chrome: Modifier = Modifier
            .shadow(
                elevation,
                shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.16f),
                spotColor = Color.Black.copy(alpha = 0.24f),
            )
            .clip(shape)
            .background(Kit.colors.surface)
            .border(
                1.dp,
                FishPiTheme.outlineStrong,
                shape,
            )
        Box(chrome) { content() }
    }
}

@Composable
internal fun RootHeader(title: String, noticeUnread: Long, openNotices: () -> Unit) = KitTopBar(title, actions = {
    NoticeAction(noticeUnread, openNotices)
})

@Composable
private fun RootControl(item: RootItem, selected: Destination, open: (Destination) -> Unit, modifier: Modifier) {
    val chat = item.destination is Destination.Chats
    dev.fishpi.mobile.ui.kit.KitTab(
        selected = if (chat) selected is Destination.Chats || selected is Destination.Room || selected is Destination.Private else selected == item.destination,
        action = false,
        onClick = { open(item.destination) },
        modifier = modifier,
        icon = { Icon(item.icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
        label = item.label,
    )
}
