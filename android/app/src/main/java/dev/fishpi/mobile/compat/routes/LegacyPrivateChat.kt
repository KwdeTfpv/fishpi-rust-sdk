package dev.fishpi.mobile.compat.routes

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.compat.privatechat.PrivateConversation
import dev.fishpi.mobile.domain.privatechat.PrivateInbox
import dev.fishpi.mobile.domain.privatechat.peerKey
import dev.fishpi.mobile.plugin.PluginManager
import dev.fishpi.mobile.ui.privatechat.PrivateSessions
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal data class PrivateOwner(val inbox: PrivateInbox, val foreground: Boolean)
internal val LocalPrivateOwner = staticCompositionLocalOf<PrivateOwner> { error("缺少账号私聊所有者") }

@Composable
internal fun LegacyPrivateChatHost(session: AppSession, appInForeground: Boolean, onPrivateUnreadChange: (Long) -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val inbox = remember(session.handle) { PrivateInbox(context, session) }
    val unread by rememberUpdatedState(onPrivateUnreadChange)
    LaunchedEffect(inbox) {
        inbox.state.map { state -> state.unread }.distinctUntilChanged().collect { unread(it) }
    }
    DisposableEffect(inbox) { inbox.start(); onDispose { inbox.close() } }
    LaunchedEffect(inbox, appInForeground) { if (appInForeground) inbox.refresh() }
    CompositionLocalProvider(LocalPrivateOwner provides PrivateOwner(inbox, appInForeground), content = content)
}

@Composable
internal fun LegacyPrivateRoute(peer: String?, session: AppSession, active: Boolean, onOpenPeer: (String) -> Unit,
    onOpenUser: (String) -> Unit, onBack: () -> Unit) {
    val owner = LocalPrivateOwner.current
    val target = peer?.trim()?.takeIf { it.isNotEmpty() }
    val visible = active && owner.foreground
    val context = LocalContext.current
    val plugins = remember(session.handle) { PluginManager.init(context.applicationContext) }
    var token by remember(plugins, visible, session.handle) { mutableStateOf<PluginManager.SceneToken?>(null) }
    DisposableEffect(plugins, visible, session.handle) {
        val next = if (visible) plugins.acquireSceneToken(session.handle).also { plugins.setSceneFor(it, "privateChat") } else null
        token = next
        onDispose { if (next != null) plugins.releaseSceneToken(next); if (token === next) token = null }
    }
    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        if (target == null) {
            val state by owner.inbox.state.collectAsState()
            LaunchedEffect(owner.inbox, visible) { if (visible) owner.inbox.refresh() }
            PrivateSessions(state, onOpenPeer, owner.inbox::refresh, owner.inbox::older, onBack)
        } else key(owner.inbox, target.peerKey()) {
            val conversation = remember(owner.inbox, target.peerKey()) { owner.inbox.peer(target) }
            DisposableEffect(conversation, visible) {
                val ticket = if (visible) owner.inbox.show(conversation) else null
                onDispose { if (ticket != null) owner.inbox.hide(ticket) }
            }
            PrivateConversation(session, conversation, visible, onOpenUser, onBack)
        }
    }
}
