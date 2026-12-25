package dev.fishpi.mobile.compat.room

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.fishpi.mobile.data.ChatOnlineUser
import dev.fishpi.mobile.ui.components.FishPiAvatar
import dev.fishpi.mobile.ui.kit.*

@Composable
internal fun RoomOnline(onlineCount: Int, users: List<ChatOnlineUser>, onDismiss: () -> Unit, onOpenUser: (String) -> Unit) {
    RoomPage("在线用户 · $onlineCount", onDismiss) {
        var query by remember { mutableStateOf("") }
        val results = users.distinctBy { it.userName }.filter { it.userName.contains(query.trim(), true) }
        KitTextField(query, { query = it }, Modifier.padding(horizontal = Kit.sizes.page), label = "查找用户名", singleLine = true)
        LazyColumn(contentPadding = PaddingValues(Kit.sizes.page)) {
            if (results.isEmpty()) item { KitEmpty(if (users.isEmpty()) "正在等待在线名单同步" else "没有匹配的用户") }
            items(results, key = { it.userName }) { user ->
                Row(Modifier.fillMaxWidth().clickable { onDismiss(); onOpenUser(user.userName) }.heightIn(min = KitSpacing.touch), horizontalArrangement = Arrangement.spacedBy(KitSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                    FishPiAvatar(user.avatarUrl, user.userName, user.userName, size = KitSpacing.top - KitSpacing.lg)
                    Text(user.userName, color = Kit.colors.text)
                }
                KitHairline()
            }
        }
    }
}
