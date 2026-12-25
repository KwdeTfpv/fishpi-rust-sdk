package dev.fishpi.mobile.compat.privatechat

import dev.fishpi.mobile.ui.kit.KitIcons
import androidx.compose.ui.unit.dp

import dev.fishpi.mobile.ui.back.BackLayer
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.recyclerview.widget.LinearLayoutManager
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.compat.room.render.RoomMessageList
import dev.fishpi.mobile.domain.privatechat.*
import dev.fishpi.mobile.shared.message.*
import dev.fishpi.mobile.shared.message.native.NativeMessageListController
import dev.fishpi.mobile.ui.content.ContentLinkPage
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.overlay.LocalMediaOverlay
import dev.fishpi.mobile.ui.privatechat.PrivateHint
import dev.fishpi.mobile.ui.room.composer.RoomTray
import dev.fishpi.mobile.ui.room.composer.rememberKeyboardSlotHeight

@Composable
internal fun PrivateConversation(session: AppSession, peer: PrivatePeer, visible: Boolean, openUser: (String) -> Unit, back: () -> Unit) {
    val state by peer.state.collectAsState()
    val viewer = LocalMediaOverlay.current
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val controller = remember(peer) { NativeMessageListController() }
    val render = remember(state.lines) { state.lines.mapIndexed { index, line ->
        ChatListItem(line.message, messageTimeSeparator(state.lines.getOrNull(index - 1)?.message, line.message),
            line.message.toRenderHints(line.revoked), revoked = line.revoked, echoKey = line.key)
    } }
    var tray by remember { mutableStateOf(RoomTray.None) }
    var menu by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf<String?>(null) }
    var anchor by rememberSaveable { mutableStateOf<String?>(null) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val restore = remember { anchor to offset }
    var restoring by remember { mutableStateOf(restore.first != null) }
    val readable = visible && viewer.request == null && menu == null && confirm == null && link == null && !restoring
    val reportViewport by rememberUpdatedState<() -> Unit> {
        val layout = controller.recyclerView?.layoutManager as? LinearLayoutManager
        val items = controller.adapter?.currentItems.orEmpty()
        val first = layout?.findFirstVisibleItemPosition() ?: -1
        val last = layout?.findLastVisibleItemPosition() ?: -1
        if (!restoring && first in items.indices && last in items.indices) {
            val key = items[first].echoKey
            anchor = if (last == items.lastIndex) null else key
            offset = (layout?.findViewByPosition(first)?.top ?: 0) - (controller.recyclerView?.paddingTop ?: 0)
        }
        val lastServer = if (readable && first in items.indices && last in items.indices)
            items.subList(first, last + 1).lastOrNull { !it.message.oId.startsWith("local:") }?.message?.let { PrivateLedger.key(it) } else null
        peer.viewport(lastServer, controller.isNearBottom())
    }
    LaunchedEffect(visible, readable, state.lines, state.loading) {
        if (!visible) return@LaunchedEffect
        withFrameNanos { }
        val view = controller.recyclerView
        if (restoring && view != null && controller.adapter?.currentItems?.isNotEmpty() == true) {
            val index = controller.adapter?.currentItems?.indexOfFirst { it.echoKey == restore.first } ?: -1
            if (index >= 0) (view.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(index, restore.second)
            restoring = false
        }
        if (!readable) peer.viewport(null, controller.isNearBottom()) else view?.postOnAnimation { reportViewport() }
    }
    DisposableEffect(peer) { onDispose { peer.viewport(null, true) } }
    val trayActive = visible && tray != RoomTray.None && viewer.request == null && link == null && menu == null && confirm == null
    BackLayer("private-tray-${state.peer.id}", trayActive) { tray = RoomTray.None }
    val density = LocalDensity.current
    val navBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val imeBottom = with(density) { WindowInsets.ime.getBottom(this).toDp() }
    val follow = (imeBottom - navBottom).coerceAtLeast(0.dp)
    val panelHeight = rememberKeyboardSlotHeight(imeBottom, navBottom)
    val slotHeight = maxOf(panelHeight, follow)
    var holdSlot by remember { mutableStateOf(false) }
    var imeBridging by remember { mutableStateOf(false) }
    val extraBottom = if (tray != RoomTray.None) 0.dp else maxOf(follow, if (holdSlot) slotHeight else 0.dp)
    val keyboard = LocalSoftwareKeyboardController.current
    val imeShowing = imeBottom > navBottom + 1.dp
    LaunchedEffect(imeShowing) {
        if (imeShowing) {
            imeBridging = true
            holdSlot = true
            tray = RoomTray.None
        }
    }
    LaunchedEffect(tray) {
        when {
            tray != RoomTray.None -> {
                holdSlot = true
                keyboard?.hide()
            }
            imeBridging || imeShowing -> Unit
            else -> {
                holdSlot = false
                imeBridging = false
            }
        }
    }
    LaunchedEffect(follow) {
        if (imeBridging && follow >= panelHeight - 8.dp) {
            holdSlot = false
            imeBridging = false
        }
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = extraBottom)) {
        val status = state.status
        val down = status.contains("失败") || status.contains("断开") || status.contains("error", true) || status.contains("closed", true)
        KitTopBar(
            state.peer.title,
            { if (trayActive) tray = RoomTray.None else back() },
            subtitle = status.takeUnless { it.isBlank() || down },
        ) {
            if (!state.peer.builtin && state.peer.userName.isNotBlank()) KitIconAction(KitIcons.PersonOutline, "查看对方资料", { openUser(state.peer.userName) })
        }
        if (down) PrivateHint(status, "重连", peer::reconnect)
        if (state.loading && render.isEmpty()) KitBrandLoading("正在读取消息", modifier = Modifier.fillMaxWidth().padding(KitSpacing.xl))
        state.historyError?.let { PrivateHint("历史：$it", "重试", peer::refresh) }
        state.pageError?.let { PrivateHint("更早消息：$it", "重试") { peer.older(controller::capturePrependAnchor) } }
        state.readError?.let { PrivateHint("已读回执：$it", "重试", peer::retryRead) }
        state.actionError?.let { PrivateHint(it, "关闭") { peer.errorMessage(null) } }
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            RoomMessageList(render, session.user.userName, true, state.scroll, !restoring, null, active = visible, modifier = Modifier.fillMaxSize(),
                onNearBottomChanged = { reportViewport() }, onNearTopChanged = { near ->
                    if (near && !restoring && state.pageError == null) peer.older(controller::capturePrependAnchor)
                }, onVisibleRangeChanged = { _, _, _ -> reportViewport() },
                onImageClick = { images, index -> viewer.open(images, index) }, onLinkClick = { link = it },
                onLongPress = { pressed -> if (!pressed.revoked) menu = pressed.message.oId },
                onAvatarClick = { user -> if (user.isNotBlank() && !state.peer.builtin) openUser(user) }, onAvatarLongPress = {},
                onRedPacketClick = {}, onRedPacketGestureClick = { _, _ -> }, onReactionClick = { _, _ -> }, onRepeatClick = {},
                onVideoFullscreenClick = { url, playback -> viewer.openVideo(playback, url) }, onTapBlankArea = { tray = RoomTray.None; focus.clearFocus() }, controller = controller)
            if (render.isEmpty() && !state.loading && state.historyError == null) Box(Modifier.align(Alignment.Center).padding(KitSpacing.xl)) {
                KitEmpty(if (state.peer.builtin) "还没有传输记录" else "还没有消息", if (state.peer.builtin) "发送文本、图片或文件，便可跨端查看。" else "发出第一条消息，开始会话。")
            }
        }
        state.sendError?.let { PrivateHint(it, "再试一次") { peer.submit(peer.draft.state.value.text) } }
        if (!state.sending && state.unknown) {
            PrivateHint("发送结果未知，已保留原请求。", "核对历史", peer::refresh)
            val pending = state.lines.firstOrNull { it.pending }
            if (pending != null) PrivateHint("重试原消息：${pending.message.content}", "原键重试") { peer.retryPending(pending.key) }
        }
        PrivateDock(peer, state.sending, tray, onTray = { tray = it }, panelHeight = panelHeight)
    }
    val selected = state.lines.firstOrNull { it.message.oId == menu && !it.revoked }
    if (menu != null && selected == null) LaunchedEffect(menu) { menu = null }
    selected?.let { line ->
        val m = line.message
        KitDialog(onDismissRequest = { menu = null }, title = "消息操作", dismissLabel = "关闭", onConfirm = { menu = null }) {
            val quote = !line.pending && m.canQuote()
            val repeat = m.repeatableDraftContent()
            val revoke = !line.pending && m.canBeRevokedBy(session)
            Column {
                Text(m.copyableText(), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                Spacer(Modifier.height(KitSpacing.xs))
                KitActionRow(KitIcons.ContentCopy, "复制内容", onClick = { context.copyToClipboard("私信内容", m.copyableText()); menu = null }, showDivider = true)
                KitActionRow(KitIcons.PersonOutline, "复制用户名", onClick = { context.copyToClipboard("用户名", m.userName); menu = null }, showDivider = quote || repeat.isNotBlank() || revoke)
                if (line.pending && !state.sending) KitActionRow(KitIcons.Replay, "用原键重试这条私信", onClick = { peer.retryPending(line.key); menu = null })
                if (quote) KitActionRow(KitIcons.FormatQuote, "引用", onClick = { peer.draft.quote(m.toQuote()); menu = null }, showDivider = repeat.isNotBlank() || revoke)
                if (repeat.isNotBlank()) KitActionRow(KitIcons.Replay, "复读到输入框", onClick = { peer.draft.insert(repeat); menu = null }, showDivider = revoke)
                if (revoke) KitActionRow(KitIcons.DeleteOutline, "撤回", onClick = { confirm = m.oId; menu = null }, danger = true, showDivider = false)
            }
        }
    }
    confirm?.let { id -> KitDialog(onDismissRequest = { confirm = null }, title = "撤回这条消息？", confirmLabel = "撤回", onConfirm = { peer.revoke(id); confirm = null }) {
        Text("撤回后对双方都会显示为已撤回。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
    } }
    link?.let { ContentLinkPage(it, onDismiss = { link = null }) }
}
