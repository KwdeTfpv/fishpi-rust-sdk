package dev.fishpi.mobile.compat.room

import dev.fishpi.mobile.ui.kit.KitSurface

import dev.fishpi.mobile.ui.kit.KitIcons
import androidx.compose.ui.unit.dp

import dev.fishpi.mobile.feature.chat.*
import dev.fishpi.mobile.feature.chat.model.ChatConnectionState
import dev.fishpi.mobile.ui.back.LocalBackLayer
import dev.fishpi.mobile.ui.room.RoomHeader
import dev.fishpi.mobile.ui.room.RoomContextStrip

import dev.fishpi.mobile.FishPiTheme
import dev.fishpi.mobile.compat.room.composer.ChatComposerDock
import dev.fishpi.mobile.compat.room.composer.RoomTopicDraft
import dev.fishpi.mobile.ui.room.composer.rememberKeyboardSlotHeight

import dev.fishpi.mobile.ui.components.*
import dev.fishpi.mobile.feature.chat.ui.ChatLivenessFloatingOrb

import android.content.Context
import android.content.SharedPreferences
import dev.fishpi.mobile.ui.back.BackLayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import dev.fishpi.mobile.*
import dev.fishpi.mobile.compat.content.safeWebSource
import androidx.compose.ui.layout.ContentScale
import dev.fishpi.mobile.shared.message.*
import dev.fishpi.mobile.shared.message.ui.MessageActionGroup
import dev.fishpi.mobile.shared.message.ui.MessageActionSpec
import dev.fishpi.mobile.ui.components.ErrorState
import dev.fishpi.mobile.ui.components.LoadingScreen
import dev.fishpi.mobile.ui.components.consumeTaps
import dev.fishpi.mobile.ui.media.rememberChatAttachmentPicker
import dev.fishpi.mobile.ui.overlay.LocalMediaOverlay
import dev.fishpi.mobile.ui.content.ContentLinkPage
import dev.fishpi.mobile.data.ChatMediaKind
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.data.ChatFilterConfig
import dev.fishpi.mobile.feature.chat.barrage.ChatBarrageComposerState
import dev.fishpi.mobile.feature.chat.barrage.ChatBarrageUiModel
import dev.fishpi.mobile.feature.chat.barrage.ui.ChatBarrageOverlay
import dev.fishpi.mobile.compat.looks.RoomLooks
import dev.fishpi.mobile.compat.content.ReportDialog
import dev.fishpi.mobile.feature.chat.appearance.AppearanceShopUiState
import dev.fishpi.mobile.shared.message.native.MessageActionAnchor
import dev.fishpi.mobile.compat.room.render.RoomMessageList
import dev.fishpi.mobile.shared.message.native.rememberNativeMessageListController
import dev.fishpi.mobile.feature.redpacket.RedPacketAction
import dev.fishpi.mobile.feature.redpacket.RedPacketFormState
import dev.fishpi.mobile.feature.redpacket.toRedPacketResultUiModel
import dev.fishpi.mobile.ui.components.ChatToolAction
import dev.fishpi.mobile.plugin.PluginToolbarAction
import dev.fishpi.mobile.plugin.PluginToolbarEntry
import dev.fishpi.mobile.utils.appendDraftBlock
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ChatPluginFloatPrefsName = "chat_plugin_float"
private const val ChatPluginFloatXKey = "x"
private const val ChatPluginFloatYKey = "y"
private const val ChatPluginFloatHiddenKey = "hidden"
private const val ChatPluginFloatUnset = Int.MIN_VALUE
private const val AUTO_HISTORY_LOAD_DEBOUNCE_MS = 300L
private const val AUTO_HISTORY_LOAD_MAX_ATTEMPTS = 2

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LegacyRoomScene(
    chatFilters: ChatFilterConfig,
    onSaveChatFilters: (ChatFilterConfig) -> Unit,
    active: Boolean,
    bridge: DefaultChatUiBridge,
    topicReference: RoomTopicDraft,
    onLocate: (String) -> Unit,
    connection: ChatConnectionState,
    noticeUnread: Long = 0L,
    privateUnread: Long,
    onOpenNotice: () -> Unit,
    onOpenPrivate: () -> Unit,
    onOpenUserProfile: (String) -> Unit = {},
    onBack: () -> Unit = {},
    liveness: Double?,
    barrages: List<ChatBarrageUiModel>,
    barrageComposer: ChatBarrageComposerState,
    chatAppearance: ChatAppearanceUiState,
    appearanceShop: AppearanceShopUiState,
    dispatch: (ChatAction) -> Unit,
    reviewWrite: (() -> Unit)?,
) {
    val session = LocalAppSession.current
    val chatListController = rememberNativeMessageListController()
    val viewport = rememberRoomViewport()
    val imeVisible = WindowInsets.isImeVisible
    val backLayers = LocalBackLayer.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val imageLoader = rememberFishPiImageLoader()
    val messages = bridge.messages
    val isLoading = bridge.isLoading
    val isLoadingMore = bridge.isLoadingMore
    val hasMoreHistory = bridge.hasMoreHistory
    val contextWindow = bridge.contextWindow
    val loadingLater = bridge.loadingLater
    val chatTopic = bridge.chatTopic
    val chatOnlineCount = bridge.chatOnlineCount
    val chatOnlineUsers = bridge.chatOnlineUsers
    val error = bridge.error

    val unreadNewMessages = bridge.unreadNewMessages
    val redPacketJumpTargetId = bridge.redPacketJumpTargetId
    val location = bridge.location
    val imageViewer = LocalMediaOverlay.current
    val previewLinkUrl = bridge.previewLinkUrl
    var onlineUsersOpen by remember { mutableStateOf(false) }
    var chatActionsOpen by remember { mutableStateOf(false) }
    var filtersOpen by remember { mutableStateOf(false) }
    var chatAppearanceOpen by remember { mutableStateOf(false) }
    var qrScanner by remember { mutableStateOf<Any?>(null) }
    var topicEditorOpen by remember { mutableStateOf(false) }
    var topicDraft by remember { mutableStateOf("") }
    val pluginFloatPrefs = remember(context) {
        context.getSharedPreferences(ChatPluginFloatPrefsName, Context.MODE_PRIVATE)
    }
    var pluginFloatOpen by remember(pluginFloatPrefs) {
        mutableStateOf(!pluginFloatPrefs.getBoolean(ChatPluginFloatHiddenKey, false))
    }
    var expandedPluginId by remember { mutableStateOf<String?>(null) }
    var pluginFloatOffset by remember(pluginFloatPrefs) {
        mutableStateOf(
            pluginFloatPrefs.readPluginFloatOffset()
        )
    }
    LaunchedEffect(pluginFloatPrefs, pluginFloatOffset) {
        if (!pluginFloatOffset.isUnsetPluginOffset()) {
            delay(220)
            pluginFloatPrefs.edit().putInt(ChatPluginFloatXKey, pluginFloatOffset.x).putInt(ChatPluginFloatYKey, pluginFloatOffset.y).apply()
        }
    }
    val actionMessage = bridge.actionMessage
    val actionMessageRevoked = bridge.actionMessageRevoked
    val quote = bridge.quote
    val emojiPanelOpen = bridge.emojiPanelOpen
    val emojiGroups = bridge.emojiGroups
    val attachmentPanelOpen = bridge.attachmentPanelOpen
    val redPacketComposerOpen = bridge.redPacketComposerOpen
    val redPacketType = bridge.redPacketType
    val redPacketMoney = bridge.redPacketMoney
    val redPacketCount = bridge.redPacketCount
    val redPacketMessage = bridge.redPacketMessage
    val redPacketReceivers = bridge.redPacketReceivers
    val redPacketGesture = bridge.redPacketGesture
    val isSendingRedPacket = bridge.isSendingRedPacket
    val redPacketBalance = bridge.redPacketBalance
    val redPacketMembershipActive = bridge.redPacketMembershipActive
    val redPacketMembershipKnown = bridge.redPacketMembershipKnown
    val redPacketMoneyError = bridge.redPacketMoneyError
    val redPacketCountError = bridge.redPacketCountError
    val redPacketReceiversError = bridge.redPacketReceiversError

    var gestureClaim by remember(session.handle, active) { mutableStateOf<Pair<ChatRoomMessage, Int>?>(null) }
    val redPacketResult = bridge.redPacketResult
    val redPacketResultSource = bridge.redPacketResultSource
    val blockedMessagesOpen = bridge.blockedMessagesOpen
    var chatListNearBottom by remember { mutableStateOf(true) }
    var chatListNearTop by remember { mutableStateOf(false) }
    val composerCursor = remember { ChatComposerCursorState() }
    var actionAnchor by remember { mutableStateOf<MessageActionAnchor?>(null) }
    var reportTarget by remember { mutableStateOf<String?>(null) }
    val scrollToBottomRequest = bridge.scrollToBottomRequest
    val scrollToBottomMinItems = bridge.scrollToBottomMinItems
    val preloadedImageUrls = remember { LinkedHashSet<String>() }

    DisposableEffect(bridge, active) {
        if (active) bridge.setPluginScene("chatRoom")
        if (active) bridge.setPluginSystemMessageHandler {
            chatListNearBottom && actionAnchor == null
        }
        onDispose { if (active) bridge.releasePluginScene() }
    }

    LaunchedEffect(error, messages.isNotEmpty()) {
        val message = error
        if (message != null && messages.isNotEmpty()) {
            FishPiNotifier.error(message)
            bridge.clearError()
        }
    }

    val renderModel = bridge.renderModel
    val blockedMessages = renderModel.blockedMessages
    val visibleMessages = renderModel.visibleMessages
    val visibleMessageItems = renderModel.visibleItems
    val visibleItemEndMessageIndexes = renderModel.itemEndMessageIndexes
    val pluginToolbarGroups = remember(bridge.pluginToolbarEntries) {
        bridge.pluginToolbarEntries
            .groupBy { it.pluginId }
            .map { (pluginId, entries) ->
                ChatPluginToolbarGroup(
                    pluginId = pluginId,
                    title = entries.firstOrNull { it.title.isNotBlank() }?.title?.trim()
                        ?: pluginId.substringAfterLast('/').ifBlank { "插件" },
                    icon = entries.firstOrNull { it.icon.isNotBlank() }?.icon.orEmpty(),
                    entries = entries,
                )
            }
    }
    LaunchedEffect(pluginToolbarGroups) {
        if (expandedPluginId != null && pluginToolbarGroups.none { it.pluginId == expandedPluginId }) {
            expandedPluginId = null
        }
    }

    fun openUserProfile(username: String) {
        val target = username.trim()
        if (target.isBlank()) return
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
        onOpenUserProfile(target)
    }

    val clipboardScope = rememberCoroutineScope()
    fun copyMessageImage(message: ChatRoomMessage) {
        val url = message.allRenderableImageUrls().firstOrNull()?.takeIf { it.isNotBlank() } ?: return
        clipboardScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { context.copyImageToClipboard(url) }
            }.onSuccess {
                FishPiNotifier.success("图片已复制")
            }.onFailure {
                FishPiNotifier.error(it.message ?: "复制图片失败")
            }
        }
    }
    fun copyMessageImageLink(message: ChatRoomMessage) {
        val url = message.allRenderableImageUrls().firstOrNull()?.takeIf { it.isNotBlank() } ?: return
        context.copyToClipboard("图片链接", url)
        FishPiNotifier.success("图片链接已复制")
    }

    val attachmentPicker = rememberChatAttachmentPicker(
        onPicked = { uri, isVideo -> dispatch(ChatAction.PickAttachment(uri, isVideo)) },
        onError = { message -> bridge.showError(message) },
    )
    val chatToolActions = listOf(
        ChatToolAction(
            id = "gallery",
            label = "相册",
            icon = KitIcons.PhotoLibrary,
            enabled = true,
            iconTint = FishPiTheme.toolGallery,
            iconBackground = FishPiTheme.toolGallery.copy(alpha = 0.12f),
            onClick = {
                bridge.closeAttachmentPanel()
                attachmentPicker.openGallery()
            },
        ),
        ChatToolAction(
            id = "camera",
            label = "拍照",
            icon = KitIcons.AddAPhoto,
            enabled = true,
            iconTint = FishPiTheme.toolCamera,
            iconBackground = FishPiTheme.toolCamera.copy(alpha = 0.12f),
            onClick = {
                bridge.closeAttachmentPanel()
                attachmentPicker.openCamera()
            },
        ),
        ChatToolAction(
            id = "file",
            label = "文件",
            icon = KitIcons.AttachFile,
            enabled = true,
            iconTint = FishPiTheme.accent,
            iconBackground = FishPiTheme.accent.copy(alpha = 0.10f),
            onClick = {
                bridge.closeAttachmentPanel()
                attachmentPicker.openFile()
            },
        ),
        ChatToolAction(
            id = "qr-scan",
            label = "扫码",
            icon = KitIcons.QrCodeScanner,
            enabled = true,
            iconTint = FishPiTheme.accent,
            iconBackground = FishPiTheme.accent.copy(alpha = 0.10f),
            onClick = {
                bridge.closeAttachmentPanel()
                dispatch(ChatAction.CloseEmojiPanel)
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                qrScanner = Any()
            },
        ),
        ChatToolAction(
            id = "red-packet",
            label = "红包",
            icon = KitIcons.CardGiftcard,
            enabled = true,
            iconTint = FishPiTheme.toolRedPacket,
            iconBackground = FishPiTheme.toolRedPacket.copy(alpha = 0.12f),
            onClick = {
                dispatch(ChatAction.OpenRedPacketComposer)
            },
        ),
        ChatToolAction(
            id = "barrager",
            label = "弹幕",
            icon = KitIcons.AlternateEmail,
            enabled = true,
            iconTint = FishPiTheme.accent,
            iconBackground = FishPiTheme.accent.copy(alpha = 0.10f),
            onClick = {
                bridge.closeAttachmentPanel()
                dispatch(ChatAction.OpenBarragerComposer)
            },
        ),
        ChatToolAction(
            id = "topic",
            label = "话题",
            icon = KitIcons.Tag,
            enabled = true,
            iconTint = FishPiTheme.accent,
            iconBackground = FishPiTheme.accent.copy(alpha = 0.10f),
            onClick = {
                bridge.closeAttachmentPanel()
                topicDraft = ""
                topicEditorOpen = true
            },
        ),
        ChatToolAction(
            id = "plugins",
            label = "插件",
            icon = KitIcons.Extension,
            enabled = true,
            iconTint = FishPiTheme.accent,
            iconBackground = FishPiTheme.accent.copy(alpha = 0.10f),
            onClick = {
                bridge.closeAttachmentPanel()
                bridge.openPluginManager()
            },
        ),
    )

    var autoHistoryAttempts by remember { mutableStateOf(0) }
    var failedDirection by remember(bridge, bridge.windowRevision) { mutableStateOf<Boolean?>(null) }

    fun loadMoreHistory(later: Boolean = false) {
        if (bridge.isLoadingMore) return
        val ticket = chatListController.beginRoomPrepend()
        failedDirection = null
        bridge.loadMoreHistory(later) { result ->
            when (result) {
                is HistoryResult.Page -> if (!later && result.added.isNotEmpty()) {
                    chatListController.completeRoomPrepend(ticket, result.revision, result.added.mapTo(HashSet()) { it.oId })
                }
                is HistoryResult.Failure -> {
                    failedDirection = later
                    autoHistoryAttempts = AUTO_HISTORY_LOAD_MAX_ATTEMPTS
                    bridge.showError(result.reason)
                }
                HistoryResult.Cancelled -> Unit
            }
        }
    }

    LaunchedEffect(chatListNearTop, active, isLoadingMore, location) {
        if (!chatListNearTop || !active || location != null) {
            if (!chatListNearTop) autoHistoryAttempts = 0
            return@LaunchedEffect
        }
        if (isLoadingMore) return@LaunchedEffect
        delay(AUTO_HISTORY_LOAD_DEBOUNCE_MS)
        if (autoHistoryAttempts >= AUTO_HISTORY_LOAD_MAX_ATTEMPTS) return@LaunchedEffect
        if (
            !bridge.isLoading &&
            messages.isNotEmpty() &&
            bridge.hasMoreHistory && failedDirection == null && !loadingLater
        ) {
            autoHistoryAttempts += 1
            loadMoreHistory()
        }
    }

    LaunchedEffect(session.user.userName, active) {
        if (active && !bridge.historyLoaded) bridge.refreshHistory()
    }

    LaunchedEffect(active, visibleMessages.lastOrNull()) {
        if (!active) return@LaunchedEffect
        delay(180)
        val candidates = visibleMessages
            .takeLast(16)
            .flatMap { it.preloadImages() }
            .distinctBy { it.url }
            .take(24)
            .filterNot { it.url in preloadedImageUrls }

        candidates.forEach { item ->
            imageLoader.enqueue(
                ImageRequest.Builder(context)
                    .data(item.url)
                    .size(Size(item.width, item.height))
                    .build(),
            )
            preloadedImageUrls.add(item.url)
            if (preloadedImageUrls.size > 420) {
                val oldest = preloadedImageUrls.iterator()
                repeat(80) {
                    if (oldest.hasNext()) {
                        oldest.next()
                        oldest.remove()
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .clipToBounds(),
    ) {
        RoomHeader(
            nodeName = connection.nodeName,
            statusText = connection.label,
            status = connection.status,
            privateUnread = privateUnread,
            noticeUnread = noticeUnread,
            onBack = {
                if (imeVisible) {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                } else if (!backLayers.dismissTop()) {
                    onBack()
                }
            },
            onReconnect = { dispatch(ChatAction.Reconnect) },
            onOpenPrivate = onOpenPrivate,
            onOpenMore = { chatActionsOpen = true },
        )
        RoomContextStrip(
            topic = chatTopic,
            onlineCount = chatOnlineCount,
            onQuoteTopic = {
                topicReference.select(chatTopic)
            },
            onOpenOnlineUsers = { onlineUsersOpen = true },
        )
        if (location != null && !location.ready && location.failure == null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Text("正在定位消息…", style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.TextButton(onClick = { bridge.cancelLocation(location.request) }) { Text("取消") }
            }
        }
        when {
            isLoading && messages.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingScreen("加载聊天室历史...") }
            error != null && messages.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { ErrorState(error.orEmpty(), onRetry = bridge::refreshHistory) }
            else -> Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds(),
                ) {
                    RoomMessageList(
                        items = visibleMessageItems,
                        historyRevision = renderModel.historyRevision,
                        representativeId = renderModel::representativeId,
                        selfUsername = session.user.userName,
                        showAvatars = chatFilters.showAvatars,
                        swipeQuote = chatFilters.swipeQuote,
                        swipeQuoteTriggerDp = chatFilters.swipeQuoteTriggerDp,
                        onSwipeQuote = { message -> bridge.setQuote(message.toQuote()) },
                        scrollToBottomRequest = scrollToBottomRequest,
                        scrollToBottomMinItems = scrollToBottomMinItems,
                        allowScrollToBottom = actionAnchor == null && !contextWindow && location == null && renderModel.historyRevision >= bridge.windowRevision,
                        redPacketJumpTargetId = redPacketJumpTargetId,
                        location = location?.takeIf { it.ready && renderModel.historyRevision >= bridge.windowRevision },
                        onLocateMessageHandled = bridge::onLocateMessageHandled,
                        active = active,
                        modifier = Modifier.fillMaxSize(),
                        onNearBottomChanged = { nearBottom ->
                            if (!viewport.restoring) {
                                chatListNearBottom = nearBottom
                                if (active) bridge.onNearBottomChanged(nearBottom)
                            }
                        },
                        onNearTopChanged = { nearTop ->
                            chatListNearTop = nearTop
                        },
                        onVisibleRangeChanged = { _, lastVisible, _ ->
                            if (active && !contextWindow && !viewport.restoring && unreadNewMessages > 0 && visibleMessages.isNotEmpty() && lastVisible >= 0) {
                                val lastReadMessageIndex = visibleItemEndMessageIndexes
                                    .getOrNull(lastVisible)
                                    ?: return@RoomMessageList
                                val remaining = (visibleMessages.lastIndex - lastReadMessageIndex)
                                    .coerceAtLeast(0)
                                    .coerceAtMost(unreadNewMessages)
                                if (remaining < unreadNewMessages) {
                                    dispatch(ChatAction.NewMessagesRemainingChanged(remaining))
                                }
                            }
                        },
                        onImageClick = { images, index -> imageViewer.open(images, index) },
                        onLinkClick = bridge::showLinkPreview,
                        onLongPress = { anchor -> actionAnchor = anchor },
                        onAvatarClick = { openUserProfile(it) },
                        onAvatarLongPress = { username ->
                            val (nextInput, cursor) = insertMentionDraft(bridge.input, composerCursor.position.value, username)
                            bridge.replaceDraft(nextInput, requestFocus = true, resetInput = true)
                            composerCursor.request.value = cursor
                            composerCursor.position.value = cursor
                        },
                        onRedPacketClick = { message ->
                            dispatch(ChatAction.ClickRedPacket(message))
                        },
                        onRedPacketGestureClick = { message, gesture ->
                            gestureClaim = message to gesture
                        },
                        onReactionClick = { message, value ->
                            dispatch(ChatAction.ReactToMessage(message, value))
                        },
                        onRepeatClick = { message ->
                            dispatch(ChatAction.RepeatMessage(message))
                        },
                        onVideoFullscreenClick = { url, session ->
                            imageViewer.openVideo(session, url)
                        },
                        onTapBlankArea = {
                            bridge.closeAttachmentPanel()
                            dispatch(ChatAction.CloseEmojiPanel)
                            expandedPluginId = null
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        },
                        controller = chatListController,
                    )
                    BindRoomViewport(
                        viewport = viewport,
                        controller = chatListController,
                        listVisible = active && visibleMessageItems.isNotEmpty(),
                        explicitTarget = location != null,
                        onNearBottom = { nearBottom ->
                            chatListNearBottom = nearBottom
                            bridge.onNearBottomChanged(nearBottom)
                        },
                    )
                    ChatBarrageOverlay(
                        barrages = barrages,
                        onFinished = { dispatch(ChatAction.ClearBarrager(it)) },
                        modifier = Modifier
                            .matchParentSize()
                            .zIndex(3f),
                    )

                if (chatListNearTop) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 14.dp)
                            .zIndex(5f),
                    ) {
                        ChatOverlayPill(
                            text = when {
                                isLoadingMore && !loadingLater -> "正在加载更早消息…"
                                !hasMoreHistory -> "已经到最早消息了"
                                failedDirection == false -> "重试更早消息"
                                else -> "加载更早消息"
                            },
                            onClick = {
                                if (!isLoadingMore && hasMoreHistory) {
                                    loadMoreHistory()
                                }
                            },
                        )
                    }
                }

                ChatFloatingActions(
                    unreadNewMessages = unreadNewMessages,
                    redPacketJumpTargetId = redPacketJumpTargetId,
                    onJumpToLatest = { bridge.requestJumpToLatest() },
                    onJumpToRedPacket = { targetId ->
                        onLocate(targetId)
                        dispatch(ChatAction.ClearRedPacketJumpTarget)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = FishPiTheme.spacingPage + FishPiTheme.spacingControl, bottom = 7.dp)
                        .zIndex(5f),
                )

                ChatLivenessFloatingOrb(
                    liveness = liveness,
                    positionKey = session.user.userName.ifBlank { "chat-room" },
                    modifier = Modifier
                        .matchParentSize()
                        .zIndex(4f),
                )
                if (pluginToolbarGroups.isNotEmpty()) {
                    ChatPluginFloatingPanel(
                        groups = pluginToolbarGroups,
                        expandedPluginId = expandedPluginId,
                        expanded = pluginFloatOpen,
                        offset = pluginFloatOffset,
                        onOffsetChange = { nextOffset ->
                            pluginFloatOffset = nextOffset
                        },
                        onDismiss = {
                            expandedPluginId = null
                        },
                        onSelectPlugin = { group ->
                            expandedPluginId = if (expandedPluginId == group.pluginId) null else group.pluginId
                        },
                        onAction = { entry, action ->
                            bridge.emitPluginToolbarAction(entry, action.id)
                        },
                        modifier = Modifier
                            .matchParentSize()
                            .zIndex(7f),
                    )
                }
                }
            }
        }

        if (reviewWrite != null) {
            androidx.compose.material3.TextButton(modifier = Modifier.fillMaxWidth(), onClick = reviewWrite) {
                Text("处理未决操作")
            }
        }
        if (contextWindow) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Text("历史消息", style = MaterialTheme.typography.labelLarge)
                if (bridge.hasLaterHistory) {
                    androidx.compose.material3.TextButton(onClick = { loadMoreHistory(later = true) }, enabled = !isLoadingMore) {
                        Text(when {
                            loadingLater -> "加载中…"
                            failedDirection == true -> "重试后续消息"
                            else -> "加载后续消息"
                        })
                    }
                }
                androidx.compose.material3.TextButton(onClick = bridge::requestJumpToLatest) { Text("回到最新") }
            }
        }

        val composerShape = RoundedCornerShape(dev.fishpi.mobile.ui.kit.Kit.sizes.shell)
        val trayOpen = bridge.emojiPanelOpen || bridge.attachmentPanelOpen
        val density = LocalDensity.current
        val navBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val imeBottom = with(density) { WindowInsets.ime.getBottom(this).toDp() }
        val follow = (imeBottom - navBottom).coerceAtLeast(0.dp)
        val panelHeight = rememberKeyboardSlotHeight(imeBottom, navBottom)
        val slotHeight = maxOf(panelHeight, follow)
        var holdSlot by remember { mutableStateOf(false) }
        var imeBridging by remember { mutableStateOf(false) }
        val extraBottom = if (trayOpen) 0.dp else maxOf(follow, if (holdSlot) slotHeight else 0.dp)
        LaunchedEffect(imeVisible) {
            if (imeVisible) {
                imeBridging = true
                holdSlot = true
                bridge.closeAttachmentPanel()
                dispatch(ChatAction.CloseEmojiPanel)
            }
        }
        LaunchedEffect(trayOpen) {
            when {
                trayOpen -> {
                    holdSlot = true
                    keyboardController?.hide()
                }
                imeBridging || imeVisible -> Unit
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
        val consumedInsets = WindowInsets.ime.union(WindowInsets.navigationBars)
        Box(
            modifier = Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(bottom = extraBottom)
                .consumeWindowInsets(consumedInsets)
                .padding(
                    start = 8.dp,
                    end = 8.dp,
                    bottom = 8.dp,
                ),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth()
                    .shadow(elevation = 6.dp, shape = composerShape)
                    .clip(composerShape),
            ) {
                ChatComposerDock(
                    bridge = bridge,
                    dispatch = dispatch,
                    topic = topicReference,
                    sendOnEnter = chatFilters.sendOnEnter,
                    cursorRequest = composerCursor.request.value,
                    onCursor = { composerCursor.position.value = it },
                    cursorHandled = { composerCursor.request.value = null },
                    toolActions = chatToolActions,
                    panelHeight = panelHeight,
                    modifier = Modifier,
                )
            }
        }
    }
    ChatOverlayHost {
        if (onlineUsersOpen) {
            RoomOnline(
                onlineCount = chatOnlineCount,
                users = chatOnlineUsers,
                onDismiss = { onlineUsersOpen = false },
                onOpenUser = { username ->
                    openUserProfile(username)
                },
            )
        }
        if (chatActionsOpen) {
            RoomActionsOverlay(
                onlineCount = chatOnlineCount,
                noticeUnread = noticeUnread,
                pluginFloatAvailable = pluginToolbarGroups.isNotEmpty(),
                pluginFloatVisible = pluginFloatOpen,
                onDismiss = { chatActionsOpen = false },
                onOpenNotice = {
                    chatActionsOpen = false
                    onOpenNotice()
                },
                onOpenOnlineUsers = {
                    chatActionsOpen = false
                    onlineUsersOpen = true
                },
                onReconnect = {
                    chatActionsOpen = false
                    dispatch(ChatAction.Reconnect)
                },
                onOpenBlocked = {
                    chatActionsOpen = false
                    bridge.showBlockedMessages()
                },
                onOpenFilters = {
                    chatActionsOpen = false
                    filtersOpen = true
                },
                onOpenAppearance = {
                    chatActionsOpen = false
                    chatAppearanceOpen = true
                    dispatch(ChatAction.LoadChatAppearance)
                    dispatch(ChatAction.LoadAppearanceShop)
                },
                onTogglePluginFloat = {
                    chatActionsOpen = false
                    pluginFloatOpen = !pluginFloatOpen
                    if (!pluginFloatOpen) {
                        expandedPluginId = null
                    }
                    pluginFloatPrefs.edit()
                        .putBoolean(ChatPluginFloatHiddenKey, !pluginFloatOpen)
                        .apply()
                },
            )
        }
        if (filtersOpen) {
            Box(Modifier.fillMaxSize().statusBarsPadding()) {
                RoomFilters(
                    config = chatFilters,
                    onSave = onSaveChatFilters,
                    onDismiss = { filtersOpen = false },
                )
            }
        }
        if (chatAppearanceOpen) {
            BackLayer(
                key = "chat-appearance",
                enabled = true,
                onBack = { chatAppearanceOpen = false },
            )
            RoomLooks(
                appearance = chatAppearance,
                shop = appearanceShop,
                avatarUrl = session.user.userAvatarUrl,
                onDismiss = { chatAppearanceOpen = false },
                onSelectBubble = { dispatch(ChatAction.SelectChatBubble(it)) },
                onSelectFrame = { dispatch(ChatAction.SelectChatFrame(it)) },
                onSave = { dispatch(ChatAction.SaveChatAppearance) },
                onRetryEquip = { dispatch(ChatAction.RetryChatAppearance) },
                onRefresh = {
                    dispatch(ChatAction.LoadChatAppearance)
                    dispatch(ChatAction.LoadAppearanceShop)
                },
                onConfirmPurchase = { productId, days ->
                    dispatch(ChatAction.ConfirmAppearancePurchase(productId, days))
                },
                onRetryPurchase = { dispatch(ChatAction.RetryAppearancePurchase) },
                onDismissPurchase = { dispatch(ChatAction.DismissAppearancePurchase) },
            )
        }
        if (active) qrScanner?.let { instance ->
            key(instance) {
                val close = { if (qrScanner === instance) qrScanner = null }
                FishPiFullScreenDialog(onDismissRequest = close) {
                    QrScannerScreen(
                        onResult = { raw ->
                            if (qrScanner === instance && active && raw.isNotBlank()) {
                                close()
                                val nextInput = appendDraftBlock(bridge.input, raw.trim())
                                bridge.replaceDraft(nextInput, requestFocus = true, resetInput = true)
                            }
                        },
                        onClose = close,
                    )
                }
            }
        }
        reportTarget?.let { id -> ReportDialog(handle = session.handle, targetType = 3, targetId = id, targetTitle = "聊天消息", onDismiss = { reportTarget = null }) }
        previewLinkUrl?.let { linkUrl ->
            ContentLinkPage(url = linkUrl, onDismiss = bridge::dismissLinkPreview, onLocate = onLocate)
        }

        @Composable
        fun messageTools(message: ChatRoomMessage, revoked: Boolean, anchor: MessageActionAnchor?) {
            val image = message.allRenderableImageUrls().firstOrNull()
            val actions = dev.fishpi.mobile.shared.message.ui.bubbleMessageActionSpecs(
                message = message, revoked = revoked, canRevoke = message.canBeRevokedBy(session, revoked, others = true),
                onCopyContent = { context.copyToClipboard("消息内容", message.copyableText()) },
                onCopyUsername = { context.copyToClipboard("用户名", message.userName.ifBlank { message.displayName }) },
                onQuote = { bridge.setQuote(message.toQuote()) }, onRepeat = { dispatch(ChatAction.RepeatMessage(message)) },
                onRevoke = { dispatch(ChatAction.RevokeMessage(message)) }, onReactions = null,
                onCopyImage = image?.let { { copyMessageImage(message) } }, onCopyImageLink = image?.let { { copyMessageImageLink(message) } },
                onFavoriteEmoji = image?.let { { bridge.favoriteEmoji(it) } },
                extraActions = buildList {
                    bridge.pluginMenuActions.forEach { action -> add(MessageActionSpec(action.label, KitIcons.Extension, action.enabled, onClick = { bridge.emitPluginMenuAction(action, message) }, group = MessageActionGroup.Extra)) }
                    if (message.oId.isNotBlank() && !revoked) add(MessageActionSpec("举报", KitIcons.Info, true, onClick = { reportTarget = message.oId; actionAnchor = null; bridge.dismissMessageActions() }, group = MessageActionGroup.Extra))
                },
            )
            RoomMessageTools(message, anchor, actions, onReaction = { dispatch(ChatAction.ReactToMessage(message, it)) }, onDismiss = { actionAnchor = null; bridge.dismissMessageActions() })
        }

        val selectedMessage = if (blockedMessagesOpen) null else actionAnchor?.message ?: actionMessage
        selectedMessage?.let { message ->
            messageTools(message, actionAnchor?.revoked ?: actionMessageRevoked, actionAnchor)
        }
        if (barrageComposer.open) RoomPaidText(
            title = "发弹幕",
            cost = if (barrageComposer.isLoadingCost) "正在查询…" else barrageComposer.costLabel.removePrefix("消耗 "),
            value = barrageComposer.input, limit = 80, enabled = !barrageComposer.isSending, error = barrageComposer.error,
            onChange = { dispatch(ChatAction.ChangeBarragerContent(it)) }, onConfirm = { dispatch(ChatAction.SendBarrager) },
            onDismiss = { dispatch(ChatAction.DismissBarragerComposer) }, ready = !barrageComposer.isLoadingCost && barrageComposer.costLabel.startsWith("消耗 "),
            confirmLabel = "发送弹幕", hint = "弹幕会立即出现在聊天室屏幕上，所有在线用户可见。",
        )
        if (topicEditorOpen) RoomPaidText(
            title = "更改话题", cost = "16 积分", costLabel = "本次消耗", value = topicDraft, limit = 64,
            enabled = true, error = null, onChange = { topicDraft = it }, onConfirm = { dispatch(ChatAction.SetTopic(topicDraft)); topicEditorOpen = false },
            onDismiss = { topicEditorOpen = false }, ready = topicDraft.trim() != chatTopic.trim(),
            confirmLabel = "更改话题",
            hint = "当前话题：#${chatTopic.ifBlank { "暂无" }}#。话题写成 #话题# 形式，不合法字符由服务端过滤。",
        )
        if (redPacketComposerOpen) {
            FishPiFullScreenDialog(
            onDismissRequest = { dispatch(ChatAction.DismissRedPacketComposer) },
            
        ) {
            FishPiOverlayWindow {
            RoomPacketForm(
                catalog = bridge.packetTypes,
                loading = bridge.packetCatalogLoading,
                status = bridge.packetCatalogStatus,
                form = RedPacketFormState(
                    type = redPacketType,
                    money = redPacketMoney,
                    count = redPacketCount,
                    message = redPacketMessage,
                    receivers = redPacketReceivers,
                    gesture = redPacketGesture,
                    balance = redPacketBalance,
                    membershipActive = redPacketMembershipActive,
                    membershipKnown = redPacketMembershipKnown,
                    isSending = isSendingRedPacket,
                    moneyError = redPacketMoneyError,
                    countError = redPacketCountError,
                    receiversError = redPacketReceiversError,
                ),
                dispatch = { action ->
                    when (action) {
                        is RedPacketAction.ConfirmSend -> dispatch(ChatAction.SendRedPacket(action.form, action.acceptLoss))
                        RedPacketAction.RetryCatalog -> dispatch(ChatAction.RetryPacketCatalog)
                        RedPacketAction.Dismiss -> dispatch(ChatAction.DismissRedPacketComposer)
                        is RedPacketAction.TypeChanged -> dispatch(ChatAction.ChangeRedPacketType(action.value))
                        is RedPacketAction.MoneyChanged -> dispatch(ChatAction.ChangeRedPacketMoney(action.value))
                        is RedPacketAction.CountChanged -> dispatch(ChatAction.ChangeRedPacketCount(action.value))
                        is RedPacketAction.MessageChanged -> dispatch(ChatAction.ChangeRedPacketMessage(action.value))
                        is RedPacketAction.ReceiversChanged -> dispatch(ChatAction.ChangeRedPacketReceivers(action.value))
                        is RedPacketAction.GesturePicked -> dispatch(ChatAction.ChangeRedPacketGesture(action.value))
                    }
                },
            )
            }
            }
        }

        redPacketResult?.let { result ->
            FishPiFullScreenDialog(
            onDismissRequest = { dispatch(ChatAction.ClearRedPacketResult) },
            
        ) {
            FishPiOverlayWindow {
                RoomPacketReceipt(
                    state = result.toRedPacketResultUiModel(
                        senderName = redPacketResultSource?.userName.orEmpty(),
                        senderAvatar = redPacketResultSource?.userAvatarURL.orEmpty(),
                        packetMessage = redPacketResultSource?.redPacket?.message.orEmpty(),
                        selfUsername = session.user.userName,
                        selfUserId = session.user.userId,
                        finished = redPacketResultSource?.redPacket?.finished == true || result.count > 0L && result.got >= result.count,
                        senderNickname = redPacketResultSource?.userNickname.orEmpty(),
                    ),
                    onBack = { dispatch(ChatAction.ClearRedPacketResult) },
                )
            }
            }
        }

        gestureClaim?.let { (message, gesture) ->
            val packet = message.redPacket
            val current = messages.firstOrNull { it.oId == message.oId }
            val own = message.authorId.isNotBlank() && message.authorId == session.user.userId
            val available = !own && packet != null && current != null && current.redPacket == packet && !current.unavailable && packet.openable && !packet.finished
            var accepted by remember(message, gesture) { mutableStateOf(false) }
            dev.fishpi.mobile.ui.kit.KitDialog(
                title = "确认猜拳领取？",
                onDismissRequest = { gestureClaim = null },
                confirmLabel = "确认出拳",
                confirmEnabled = available && accepted,
                onConfirm = {
                    if (available && accepted && gestureClaim == (message to gesture)) {
                        gestureClaim = null
                        dispatch(ChatAction.ConfirmGestureClaim(message, gesture, accepted))
                    }
                },
            ) {
                if (own) Text("不能领取自己发出的猜拳红包。")
                else if (!available) Text("红包状态已变更，请重新选择。") else {
                    Text("${message.displayName} 的 ${packet.money} 积分红包（编号 ${packet.oId.ifBlank { message.oId }}）")
                    Text("你将出${listOf("石头", "剪刀", "布").getOrNull(gesture)}。出拳后无法更改，输掉可能扣除你的积分。")
                    dev.fishpi.mobile.ui.kit.KitCheckRow(checked = accepted, onCheckedChange = { accepted = it }, label = "我接受本次积分损失风险")
                }
            }
        }

        if (bridge.packetRiskPrompt != null) {
            RoomPacketRiskPrompt(
                onConfirm = { hide -> dispatch(ChatAction.ConfirmHeartbeatRisk(hide)) },
                onDismiss = { dispatch(ChatAction.CancelHeartbeatRisk) },
            )
        }

        if (bridge.favoriteEmojiUrl != null) {
            FishPiFullScreenDialog(
                onDismissRequest = { bridge.dismissFavoriteEmoji() },
                
            ) {
                FishPiOverlayWindow {
                    FavoriteEmojiSelectorSheet(
                        url = bridge.favoriteEmojiUrl ?: "",
                        groups = emojiGroups,
                        isLoading = bridge.isFavoritingEmoji,
                        onGroupSelected = { groupId, emojiName ->
                            bridge.confirmFavoriteEmoji(groupId, emojiName)
                        },
                        onDismiss = { bridge.dismissFavoriteEmoji() },
                    )
                }
            }
        }

        if (blockedMessagesOpen) {
            BlockedMessagesOverlay(
                messages = blockedMessages,
                selfUsername = session.user.userName,
                showAvatars = chatFilters.showAvatars,
                onImageClick = { images, index ->
                    bridge.dismissBlockedMessages()
                    imageViewer.open(images, index)
                },
                onLinkClick = {
                    bridge.dismissBlockedMessages()
                    bridge.showLinkPreview(it)
                },
                onAvatarClick = {
                    bridge.dismissBlockedMessages()
                    openUserProfile(it)
                },
                onAvatarLongPress = { username ->
                    bridge.dismissBlockedMessages()
                    val (nextInput, cursor) = insertMentionDraft(bridge.input, composerCursor.position.value, username)
                    bridge.replaceDraft(nextInput, requestFocus = true, resetInput = true)
                    composerCursor.request.value = cursor
                    composerCursor.position.value = cursor
                },
                onRedPacketClick = { message ->
                    bridge.dismissBlockedMessages()
                    dispatch(ChatAction.ClickRedPacket(message))
                },
                onReactionClick = { message, value ->
                    dispatch(ChatAction.ReactToMessage(message, value))
                },
                onLongPress = { anchor ->
                    actionAnchor = anchor
                    bridge.showMessageActions(anchor.message, anchor.revoked)
                },
                onDismiss = { bridge.dismissBlockedMessages() },
                tools = {
                    actionMessage?.let { message -> messageTools(message, actionMessageRevoked, actionAnchor) }
                },
            )
        }
    }

    BackLayer(
        key = "chat-link-preview",
        enabled = active && previewLinkUrl != null,
        onBack = { bridge.dismissLinkPreview() },
    )

    BackLayer(
        key = "chat-action-anchor",
        enabled = active && actionAnchor != null,
        onBack = { actionAnchor = null },
    )

    BackLayer(
        key = "chat-message-actions",
        enabled = active && actionMessage != null,
        onBack = { bridge.dismissMessageActions() },
    )

    BackLayer(
        key = "chat-emoji-panel",
        enabled = active && emojiPanelOpen,
        onBack = { dispatch(ChatAction.ToggleEmoji) },
    )

    BackLayer(
        key = "chat-attachment-panel",
        enabled = active && attachmentPanelOpen,
        onBack = { bridge.closeAttachmentPanel() },
    )

    BackLayer(
        key = "chat-barrage-composer",
        enabled = active && barrageComposer.open && !barrageComposer.isSending,
        onBack = { dispatch(ChatAction.DismissBarragerComposer) },
    )

    BackLayer(
        key = "chat-topic-editor",
        enabled = active && topicEditorOpen,
        onBack = { topicEditorOpen = false },
    )

    BackLayer(
        key = "chat-actions",
        enabled = active && chatActionsOpen,
        onBack = { chatActionsOpen = false },
    )

    BackLayer(
        key = "chat-qr-scanner",
        enabled = active && qrScanner != null,
        onBack = { qrScanner = null },
    )

    BackLayer(
        key = "chat-red-packet-composer",
        enabled = active && redPacketComposerOpen && !isSendingRedPacket,
        onBack = { dispatch(ChatAction.DismissRedPacketComposer) },
    )

    BackLayer(
        key = "chat-red-packet-result",
        enabled = active && redPacketResult != null,
        onBack = { dispatch(ChatAction.ClearRedPacketResult) },
    )

    BackLayer(
        key = "chat-blocked-messages",
        enabled = active && blockedMessagesOpen,
        onBack = { bridge.dismissBlockedMessages() },
    )
}

private data class ChatPreloadImage(
    val url: String,
    val width: Int,
    val height: Int,
)

private fun ChatRoomMessage.preloadImages(): List<ChatPreloadImage> {
    return buildList {
        userAvatarURL.takeIf { it.isNotBlank() }?.let {
            add(ChatPreloadImage(it, 72, 72))
        }
        mediaUrls(ChatMediaKind.Image)
            .firstOrNull()
            ?.takeIf { it.isNotBlank() && !it.isAnimatedListImageUrl() }
            ?.let {
                add(ChatPreloadImage(it, 440, 326))
            }
    }
}

private fun String.isAnimatedListImageUrl(): Boolean {
    val path = substringBefore('?').substringBefore('#').lowercase()
    return path.endsWith(".gif") || contains("image/gif", ignoreCase = true)
}

private fun insertMentionDraft(current: String, cursor: Int, username: String): Pair<String, Int> {
    val user = username.trim()
    if (user.isBlank()) {
        return current to cursor.coerceIn(0, current.length)
    }
    val insertAt = cursor.coerceIn(0, current.length)
    val before = current.substring(0, insertAt)
    val after = current.substring(insertAt)
    val mention = "@$user "
    val prefix = if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
    val suffix = if (after.isNotEmpty() && !after.first().isWhitespace()) " " else ""
    val inserted = prefix + mention + suffix
    val next = before + inserted + after
    return next to (insertAt + prefix.length + mention.length)
}

private data class ChatPluginToolbarGroup(
    val pluginId: String,
    val title: String,
    val icon: String = "",
    val entries: List<PluginToolbarEntry>,
)

@Composable
private fun ChatPluginFloatingPanel(
    groups: List<ChatPluginToolbarGroup>,
    expandedPluginId: String?,
    expanded: Boolean,
    offset: IntOffset,
    onOffsetChange: (IntOffset) -> Unit,
    onDismiss: () -> Unit,
    onSelectPlugin: (ChatPluginToolbarGroup) -> Unit,
    onAction: (PluginToolbarEntry, PluginToolbarAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFishPiPalette.current
    val density = LocalDensity.current
    val selectedGroup = groups.firstOrNull { it.pluginId == expandedPluginId }
    var parentSize by remember { mutableStateOf(IntSize.Zero) }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    val defaultMargin = with(density) { 14.dp.roundToPx() }
    val bottomLift = with(density) { 94.dp.roundToPx() }
    val bookmarkInset = with(density) { 8.dp.roundToPx() }
    val snapThreshold = with(density) { 22.dp.roundToPx() }
    if (!expanded) return
    LaunchedEffect(offset, parentSize, panelSize, defaultMargin, bottomLift, bookmarkInset) {
        if (
            offset.isUnsetPluginOffset() &&
            parentSize.width > 0 &&
            parentSize.height > 0 &&
            panelSize.width > 0 &&
            panelSize.height > 0
        ) {
            onOffsetChange(
                coercePluginFloatingOffset(
                    offset = IntOffset(
                        x = parentSize.width - panelSize.width - defaultMargin,
                        y = parentSize.height - panelSize.height - bottomLift,
                    ),
                    parentSize = parentSize,
                    panelSize = panelSize,
                    edgeInset = bookmarkInset,
                )
            )
        }
    }
    val clampedOffset = remember(offset, parentSize, panelSize, bookmarkInset) {
        coercePluginFloatingOffset(
            offset = if (offset.isUnsetPluginOffset()) IntOffset.Zero else offset,
            parentSize = parentSize,
            panelSize = panelSize,
            edgeInset = bookmarkInset,
        )
    }
    val latestClampedOffset by rememberUpdatedState(clampedOffset)
    val expandUp = parentSize.height > 0 && clampedOffset.y + (panelSize.height / 2) > parentSize.height / 2
    val actions = remember(selectedGroup) {
        selectedGroup
            ?.entries
            ?.flatMap { entry -> entry.actions.map { entry to it } }
            .orEmpty()
    }
    val stackActions = selectedGroup != null && (
        actions.size > 2 ||
            clampedOffset.x < with(density) { 56.dp.roundToPx() } ||
            (parentSize.width > 0 && parentSize.width - (clampedOffset.x + panelSize.width) < with(density) { 56.dp.roundToPx() })
        )
    Box(
        modifier = modifier
            .onSizeChanged { parentSize = it },
    ) {
        val panelShape = RoundedCornerShape(FishPiTheme.radiusBox + 4.dp)
        Box(
            modifier = Modifier
                .offset { clampedOffset }
                .onSizeChanged { panelSize = it }
                .widthIn(min = 116.dp, max = 260.dp)
                .clip(panelShape)
                .background(dev.fishpi.mobile.ui.kit.Kit.colors.surface)
                .border(FishPiTheme.borderWidth, dev.fishpi.mobile.ui.kit.Kit.colors.outline, panelShape)
                .pointerInput(parentSize, panelSize) {
                    var dragOffset = IntOffset.Zero
                    detectDragGestures(
                        onDragStart = {
                            dragOffset = latestClampedOffset
                        },
                        onDragEnd = {
                            onOffsetChange(
                                snapPluginFloatingOffset(
                                    offset = dragOffset,
                                    parentSize = parentSize,
                                    panelSize = panelSize,
                                    edgeInset = bookmarkInset,
                                    threshold = snapThreshold,
                                )
                            )
                        },
                        onDragCancel = {
                            onOffsetChange(
                                coercePluginFloatingOffset(
                                    offset = dragOffset,
                                    parentSize = parentSize,
                                    panelSize = panelSize,
                                    edgeInset = bookmarkInset,
                                )
                            )
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        dragOffset = IntOffset(
                            x = dragOffset.x + dragAmount.x.roundToInt(),
                            y = dragOffset.y + dragAmount.y.roundToInt(),
                        )
                        onOffsetChange(
                            coercePluginFloatingOffset(
                                offset = dragOffset,
                                parentSize = parentSize,
                                panelSize = panelSize,
                                edgeInset = bookmarkInset,
                            )
                        )
                    }
                }
                .consumeTaps(),
        ) {
            PluginFloatingContent(
                groups = groups,
                selectedGroup = selectedGroup,
                selectedActions = actions,
                expandUp = expandUp,
                stackActions = stackActions,
                onDismiss = onDismiss,
                onSelectPlugin = onSelectPlugin,
                onAction = onAction,
            )
        }
    }
}

@Composable
private fun PluginFloatingContent(
    groups: List<ChatPluginToolbarGroup>,
    selectedGroup: ChatPluginToolbarGroup?,
    selectedActions: List<Pair<PluginToolbarEntry, PluginToolbarAction>>,
    expandUp: Boolean,
    stackActions: Boolean,
    onDismiss: () -> Unit,
    onSelectPlugin: (ChatPluginToolbarGroup) -> Unit,
    onAction: (PluginToolbarEntry, PluginToolbarAction) -> Unit,
) {
    val palette = LocalFishPiPalette.current

    @Composable
    fun SelectedPluginRow() {
        if (selectedGroup == null) return
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            PluginFloatingChip(
                text = selectedGroup.title,
                icon = selectedGroup.icon,
                selected = true,
                onClick = { onSelectPlugin(selectedGroup) },
                modifier = Modifier.weight(1f, fill = false),
            )
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KitIcons.Close,
                    contentDescription = "收起插件动作",
                    tint = palette.weakText,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }

    @Composable
    fun ChipFlow() {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selectedGroup == null) {
                groups.forEach { group ->
                    val enabled = group.entries.any { entry -> entry.actions.any { it.enabled } }
                    PluginFloatingChip(
                        text = group.title,
                        icon = group.icon,
                        enabled = enabled,
                        selected = false,
                        onClick = { onSelectPlugin(group) },
                    )
                }
            } else {
                selectedActions.forEach { (entry, action) ->
                    PluginFloatingChip(
                        text = action.label,
                        icon = action.icon,
                        enabled = action.enabled,
                        selected = false,
                        onClick = { onAction(entry, action) },
                    )
                }
            }
        }
    }

    @Composable
    fun ActionStack() {
        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            selectedActions.forEach { (entry, action) ->
                PluginFloatingChip(
                    text = action.label,
                    icon = action.icon,
                    enabled = action.enabled,
                    selected = false,
                    onClick = { onAction(entry, action) },
                    modifier = Modifier.widthIn(max = 172.dp),
                )
            }
        }
    }

    Column(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (selectedGroup != null && expandUp) {
            if (stackActions) ActionStack() else ChipFlow()
            SelectedPluginRow()
        } else {
            SelectedPluginRow()
            if (stackActions) ActionStack() else ChipFlow()
        }
    }
}

@Composable
private fun PluginFloatingChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String = "",
    enabled: Boolean = true,
    selected: Boolean = false,
) {
    val palette = LocalFishPiPalette.current
    val shape = RoundedCornerShape(FishPiTheme.radiusSelector)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) dev.fishpi.mobile.ui.kit.Kit.colors.outgoing else dev.fishpi.mobile.ui.kit.Kit.colors.raised)
            .border(FishPiTheme.borderWidth, dev.fishpi.mobile.ui.kit.Kit.colors.outline, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon.isNotBlank()) {
            PluginFloatingIcon(icon, enabled, selected)
        } else {
            PluginFloatingDot(enabled, selected)
        }
        Text(
            text = text,
            color = when {
                !enabled -> palette.weakText.copy(alpha = 0.50f)
                selected -> palette.accent
                else -> palette.onSurface
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PluginFloatingIcon(icon: String, enabled: Boolean, selected: Boolean) {
    val palette = LocalFishPiPalette.current
    val source = remember(icon) {
        if (icon.startsWith("http://") || icon.startsWith("https://")) safeWebSource(icon) else null
    }
    if (source != null) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(source).size(Size(48, 48)).build(),
            imageLoader = rememberFishPiImageLoader(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(15.dp),
            loading = {},
            error = { PluginFloatingDot(enabled, selected) },
        )
        return
    }
    val symbol = icon.trim()
    if (symbol.isNotEmpty()) {
        Text(
            text = symbol,
            color = when {
                !enabled -> palette.weakText.copy(alpha = 0.50f)
                selected -> palette.accent
                else -> palette.onSurface
            },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    } else {
        PluginFloatingDot(enabled, selected)
    }
}

@Composable
private fun PluginFloatingDot(enabled: Boolean, selected: Boolean) {
    val palette = LocalFishPiPalette.current
    Box(
        modifier = Modifier
            .size(5.dp)
            .clip(CircleShape)
            .background(
                when {
                    !enabled -> palette.weakText.copy(alpha = 0.30f)
                    selected -> palette.accent
                    else -> palette.accent.copy(alpha = 0.74f)
                }
            ),
    )
}

private fun IntOffset.isUnsetPluginOffset(): Boolean =
    x == ChatPluginFloatUnset || y == ChatPluginFloatUnset

private fun SharedPreferences.readPluginFloatOffset(): IntOffset {
    val hasX = contains(ChatPluginFloatXKey)
    val hasY = contains(ChatPluginFloatYKey)
    if (!hasX || !hasY) {
        return IntOffset(ChatPluginFloatUnset, ChatPluginFloatUnset)
    }
    val x = getInt(ChatPluginFloatXKey, ChatPluginFloatUnset)
    val y = getInt(ChatPluginFloatYKey, ChatPluginFloatUnset)
    if (x == 0 && y == 0) {
        edit()
            .remove(ChatPluginFloatXKey)
            .remove(ChatPluginFloatYKey)
            .apply()
        return IntOffset(ChatPluginFloatUnset, ChatPluginFloatUnset)
    }
    return IntOffset(x, y)
}

private fun coercePluginFloatingOffset(
    offset: IntOffset,
    parentSize: IntSize,
    panelSize: IntSize,
    edgeInset: Int,
): IntOffset {
    if (offset.isUnsetPluginOffset()) {
        return offset
    }
    if (parentSize.width <= 0 || parentSize.height <= 0 || panelSize.width <= 0 || panelSize.height <= 0) {
        return offset
    }
    val minX = -edgeInset
    val maxX = (parentSize.width - panelSize.width + edgeInset).coerceAtLeast(minX)
    val minY = edgeInset
    val maxY = (parentSize.height - panelSize.height - edgeInset).coerceAtLeast(minY)
    return IntOffset(
        x = offset.x.coerceIn(minX, maxX),
        y = offset.y.coerceIn(minY, maxY),
    )
}

private fun snapPluginFloatingOffset(
    offset: IntOffset,
    parentSize: IntSize,
    panelSize: IntSize,
    edgeInset: Int,
    threshold: Int,
): IntOffset {
    val clamped = coercePluginFloatingOffset(offset, parentSize, panelSize, edgeInset)
    if (parentSize.width <= 0 || panelSize.width <= 0) {
        return clamped
    }
    val rightBookmarkX = parentSize.width - panelSize.width + edgeInset
    val snappedX = when {
        clamped.x <= threshold -> -edgeInset
        parentSize.width - (clamped.x + panelSize.width) <= threshold -> rightBookmarkX
        else -> clamped.x
    }
    return clamped.copy(x = snappedX)
}

@Composable
private fun ChatOverlayHost(content: @Composable () -> Unit) {
    content()
}

@Composable
private fun ChatFloatingActions(
    unreadNewMessages: Int,
    redPacketJumpTargetId: String?,
    onJumpToLatest: () -> Unit,
    onJumpToRedPacket: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        redPacketJumpTargetId?.let { targetId ->
            ChatOverlayPill(
                text = "跳转到红包",
                onClick = { onJumpToRedPacket(targetId) },
            )
        }

        if (unreadNewMessages > 0) {
            ChatUnreadCountButton(
                count = unreadNewMessages,
                onClick = onJumpToLatest,
            )
        }
    }
}

@Composable
private fun ChatUnreadCountButton(
    count: Int,
    onClick: () -> Unit,
) {
    val palette = LocalFishPiPalette.current
    val label = if (count > 99) "99+" else count.toString()
    KitSurface(
        onClick = onClick,
        shape = ChatUnreadDropShape,
        color = palette.surface.copy(alpha = 0.96f),
        contentColor = palette.accent,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        border = BorderStroke(FishPiTheme.borderWidth, palette.accent.copy(alpha = 0.28f)),
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minWidth = if (count > 99) 50.dp else 42.dp, minHeight = 32.dp)
                .padding(start = 9.dp, top = 5.dp, end = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = KitIcons.KeyboardArrowDown,
                contentDescription = null,
                tint = palette.accent.copy(alpha = 0.82f),
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                color = palette.accent,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

private val ChatUnreadDropShape = GenericShape { size, _ ->
    val width = size.width
    val height = size.height
    val bodyBottom = height * 0.76f

    moveTo(width * 0.50f, height)
    quadraticTo(width * 0.58f, bodyBottom + height * 0.02f, width * 0.66f, bodyBottom)
    lineTo(width * 0.78f, bodyBottom)
    quadraticTo(width, bodyBottom, width, bodyBottom * 0.52f)
    quadraticTo(width, 0f, width * 0.72f, 0f)
    lineTo(width * 0.28f, 0f)
    quadraticTo(0f, 0f, 0f, bodyBottom * 0.52f)
    quadraticTo(0f, bodyBottom, width * 0.22f, bodyBottom)
    lineTo(width * 0.34f, bodyBottom)
    quadraticTo(width * 0.42f, bodyBottom + height * 0.02f, width * 0.50f, height)
    close()
}

@Composable
private fun ChatOverlayPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FloatingNoticePill(text = text, onClick = onClick, modifier = modifier, enabled = enabled)
}

private class ChatComposerCursorState {
    val position = mutableStateOf(0)
    val request = mutableStateOf<Int?>(null)
}
