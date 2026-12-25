package dev.fishpi.mobile.feature.chat

import android.content.Context
import dev.fishpi.mobile.apphost.AppClientTag
import dev.fishpi.mobile.core.ui.UiController
import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.feature.chat.appearance.AppearancePurchaseUiState
import dev.fishpi.mobile.feature.chat.appearance.AppearanceShopPhase
import dev.fishpi.mobile.feature.chat.appearance.AppearanceShopUiState
import dev.fishpi.mobile.feature.chat.barrage.ChatBarrageUiModel
import dev.fishpi.mobile.feature.chat.model.ChatConnectionStatus
import dev.fishpi.mobile.feature.chat.render.ChatRenderModel
import dev.fishpi.mobile.feature.chat.render.ChatRenderModelReducer
import dev.fishpi.mobile.feature.redpacket.DefaultRedPacketMessage
import dev.fishpi.mobile.feature.redpacket.RedPacketFormState
import dev.fishpi.mobile.feature.redpacket.RedPacketTypeRockPaperScissors
import dev.fishpi.mobile.feature.redpacket.defaultRedPacketMessage
import dev.fishpi.mobile.plugin.PluginManager
import dev.fishpi.mobile.plugin.PluginMenuAction
import dev.fishpi.mobile.plugin.PluginToolbarEntry
import dev.fishpi.mobile.realtime.ChatRoomEvent
import dev.fishpi.mobile.realtime.ChatRoomSnapshot
import dev.fishpi.mobile.realtime.RealtimeConnectionManager
import dev.fishpi.mobile.realtime.RealtimeLifecycleController
import dev.fishpi.mobile.realtime.RealtimeStatus
import dev.fishpi.mobile.shared.message.ChatQuote
import dev.fishpi.mobile.shared.message.repeatableDraftContent
import dev.fishpi.mobile.utils.appendDraftBlock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID

internal class ChatController(
    context: Context,
    private val sessionHandle: Long,
    private val userId: String,
    private val currentUsername: String,
    private val selfAvatarUrl: String,
    private val canRevokeOthers: Boolean = false,
    private val selfNickname: String = "",
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : UiController<ChatState, ChatAction> {
    private val rawMessages = MutableStateFlow<List<ChatRoomMessage>>(emptyList())
    private val uploadQueue = AttachmentUploadQueue.shared(context)
    private var livenessPollingJob: Job? = null
    private val pluginManager = PluginManager.get()
    private val appearanceRepository = AppearanceRepository(sessionHandle, AppearancePurchaseJournal(context.applicationContext, userId))
    private val _state = MutableStateFlow(ChatState())

    override val state: StateFlow<ChatState> = _state

    private val _effects = MutableSharedFlow<ChatEffect>(extraBufferCapacity = 16)
    val effects: SharedFlow<ChatEffect> = _effects.asSharedFlow()
    val legacyMessages: StateFlow<List<ChatRoomMessage>> = rawMessages.asStateFlow()

    private val renderReducer = ChatRenderModelReducer()
    private val renderMutex = Mutex()
    private var renderJob: Job? = null
    private var currentFilters = ChatFilterConfig()
    @Volatile
    private var lastCreatedId = ""
    private var followMessageId: String? = null
    private class PendingEcho(val localId: String, val sentContent: String, val displayContent: String) {
        var boundId: String? = null
    }
    @Volatile
    private var selfAppearance: ChatAppearanceSnapshot? = null
    @Volatile
    private var publishedBubbles: Map<String, PublishedBubble> = emptyMap()
    private var pendingEcho: PendingEcho? = null
    private val _renderModel = MutableStateFlow(ChatRenderModel())
    val renderModel: StateFlow<ChatRenderModel> = _renderModel.asStateFlow()

    private val _legacyComposerState = MutableStateFlow(ChatLegacyComposerState())
    val legacyComposerState: StateFlow<ChatLegacyComposerState> = _legacyComposerState.asStateFlow()

    private val _legacyInteractionState = MutableStateFlow(ChatLegacyInteractionState())
    val legacyInteractionState: StateFlow<ChatLegacyInteractionState> = _legacyInteractionState.asStateFlow()

    val pluginToolbarEntries: List<PluginToolbarEntry>
        get() = pluginManager.toolbarEntries
    val pluginMenuActions: List<PluginMenuAction>
        get() = pluginManager.menuActions

    private var realtimeConnectConfig: RealtimeConnectConfig? = null
    private var chatEventJob: Job? = null
    private var snapshotJob: Job? = null
    private var presenceJob: Job? = null
    private var pollingActive = false
    private var redPacketMembershipJob: Job? = null

    private val timeline = RoomTimeline(sessionHandle, scope, _state, rawMessages, ::refreshRenderModel, { currentFilters.blocksChatMessage(it) }, ::setError)
    private val writes = RoomWrites(sessionHandle, scope, { prompt -> _state.update { it.copy(pendingWrite = prompt) } }, ::setError)
    private val sessionStore = SessionStore(context.applicationContext)
    private val packets = RoomPackets(sessionHandle, userId, scope, _legacyInteractionState, writes, { sessionStore.heartbeatRiskHidden(userId) }, { sessionStore.hideHeartbeatRisk(userId) }, ::setError, { emitEffect(ChatEffect.ShowMessage(it)) }, ::reconcileReceipt)
    private var sceneToken: PluginManager.SceneToken? = null

    init {
        observeAttachmentUploads()
        RealtimeLifecycleController.ensure(sessionHandle, currentUsername)
        presenceJob = scope.launch {
            RealtimeConnectionManager.roomState(sessionHandle).collect { snapshot ->
                _state.update {
                    it.copy(
                        connection = it.connection.copy(
                            status = snapshot.status.toChatConnectionStatus(),
                            label = snapshot.label,
                            nodeName = snapshot.nodeName,
                            topic = snapshot.topic,
                            onlineCount = snapshot.onlineCount.toLong(),
                            onlineUsers = snapshot.onlineUsers,
                        ),
                    )
                }
            }
        }
        scope.launch {
            attempt { appearanceRepository.equipped() }.onSuccess { selfAppearance = it }
            attempt { appearanceRepository.bubbles() }.onSuccess { publishedBubbles = it.associateBy { bubble -> bubble.id } }
        }
    }

    fun setChatFilters(filters: ChatFilterConfig) {
        if (filters == currentFilters) return
        currentFilters = filters
        refreshRenderModel()
    }

    private fun refreshRenderModel() {
        val revision = timeline.historyRevision
        val messages = rawMessages.value
        val keys = timeline.echoKeys
        val filters = currentFilters
        renderJob?.cancel()
        renderJob = scope.launch(Dispatchers.Default) {
            val model = renderMutex.withLock {
                renderReducer.recompute(messages, filters, keys, revision).also { _renderModel.value = it }
            }
            settleFollowMessage(model)
        }
    }

    private fun settleFollowMessage(model: ChatRenderModel) {
        val pending = followMessageId ?: return
        if (state.value.location?.ready == true) {
            followMessageId = null
            return
        }
        val matched = { message: ChatRoomMessage -> message.oId == pending }
        when {
            model.visibleMessages.any(matched) -> {
                followMessageId = null
                val minimum = model.visibleItems.size
                _state.update {
                    it.copy(
                        scrollToBottomRequest = it.scrollToBottomRequest + 1,
                        scrollToBottomMinItems = minimum,
                    )
                }
            }
            model.blockedMessages.any(matched) -> followMessageId = null
            rawMessages.value.none { it.oId == pending } && !timeline.hasBoundEcho(pending) -> followMessageId = null
        }
    }

    override fun dispatch(action: ChatAction) {
        when (action) {
            ChatAction.Reconnect -> reconnectRealtime()
            ChatAction.LoadChatAppearance, ChatAction.RetryChatAppearance -> loadChatAppearance()
            is ChatAction.SelectChatBubble -> selectChatBubble(action.bubbleId)
            is ChatAction.SelectChatFrame -> selectChatFrame(action.frameId)
            ChatAction.SaveChatAppearance -> saveChatAppearance()
            ChatAction.LoadAppearanceShop -> loadAppearanceShop()
            is ChatAction.ConfirmAppearancePurchase -> confirmAppearancePurchase(action.quote)
            ChatAction.RetryAppearancePurchase -> retryAppearancePurchase()
            ChatAction.DismissAppearancePurchase -> dismissAppearancePurchase()
            ChatAction.JumpToBottom -> {
                if (!timeline.latest()) {
                    val revision = timeline.historyRevision
                    refreshHistory(onSuccess = {
                        if (timeline.inContext && timeline.historyRevision == revision && state.value.location == null) dispatch(ChatAction.JumpToBottom)
                    })
                    return
                }
                _state.update {
                    it.copy(
                        unreadNewMessages = 0,
                        scrollToBottomRequest = it.scrollToBottomRequest + 1,
                        scrollToBottomMinItems = 0,
                        shouldFollowBottom = true,
                    )
                }
            }
            is ChatAction.NewMessagesRemainingChanged -> _state.update {
                val remaining = action.remaining.coerceAtLeast(0)
                if (remaining >= it.unreadNewMessages || it.location?.ready == true) {
                    it
                } else {
                    it.copy(
                        unreadNewMessages = remaining,
                        shouldFollowBottom = if (remaining == 0) true else it.shouldFollowBottom,
                    )
                }
            }
            is ChatAction.FollowBottomChanged -> _state.update {
                if (it.contextWindow || it.location?.ready == true) return@update it
                it.copy(
                    shouldFollowBottom = action.value,
                    unreadNewMessages = if (action.value) 0 else it.unreadNewMessages,
                )
            }
            is ChatAction.ChangeInput -> replaceDraft(action.value)
            is ChatAction.ChangeCursor -> changeCursor(action.position)
            is ChatAction.SendText -> sendText(action)
            is ChatAction.ResolveWrite -> writes.resolve(action.promptId, action.proceed)
            is ChatAction.SetTopic -> setTopic(action.topic)
            is ChatAction.PickAttachment -> pickAttachment(action.uri, action.isVideo)
            is ChatAction.RemoveAttachment -> removeAttachment(action.index)
            is ChatAction.RetryAttachment -> retryAttachment(action.index)
            is ChatAction.RevokeMessage -> revokeMessage(action.message)
            is ChatAction.ReactToMessage -> reactToMessage(action.message, action.reaction)
            is ChatAction.RepeatMessage -> repeatMessage(action.message)
            ChatAction.ToggleEmoji -> toggleEmoji()
            ChatAction.OpenEmojiPanel -> openEmojiPanel()
            ChatAction.CloseEmojiPanel -> closeEmojiPanel()
            is ChatAction.SelectEmojiGroup -> selectEmojiGroup(action.groupId)
            is ChatAction.PickEmoji -> pickEmoji(action.name, action.url)
            ChatAction.SearchMention -> searchMention()
            is ChatAction.PickMention -> pickMention(action.username)
            ChatAction.OpenBarragerComposer -> openBarragerComposer()
            ChatAction.DismissBarragerComposer -> dismissBarragerComposer()
            is ChatAction.ChangeBarragerContent -> changeBarragerContent(action.value)
            ChatAction.SendBarrager -> sendBarrager()
            is ChatAction.ClearBarrager -> clearBarrager(action.id)
            ChatAction.OpenRedPacketComposer -> openRedPacketComposer()
            ChatAction.DismissRedPacketComposer -> dismissRedPacketComposer()
            is ChatAction.ChangeRedPacketType -> changeRedPacketType(action.value)
            is ChatAction.ChangeRedPacketMoney -> updateInteraction { it.copy(redPacketMoney = action.value, redPacketMoneyError = null) }
            is ChatAction.ChangeRedPacketCount -> updateInteraction { it.copy(redPacketCounts = it.redPacketCounts + (it.redPacketType to action.value), redPacketCountError = null) }
            is ChatAction.ChangeRedPacketMessage -> updateInteraction { it.copy(redPacketMessage = action.value) }
            is ChatAction.ChangeRedPacketReceivers -> updateInteraction { it.copy(redPacketReceivers = action.value, redPacketReceiversError = null) }
            is ChatAction.ChangeRedPacketGesture -> updateInteraction { it.copy(redPacketGesture = action.value) }
            is ChatAction.SendRedPacket -> packets.send(action.form, action.acceptLoss)
            ChatAction.RetryPacketCatalog -> packets.loadTypes()
            is ChatAction.ClickRedPacket -> packets.click(action.message)
            is ChatAction.ConfirmGestureClaim -> {
                val current = rawMessages.value.firstOrNull { it.oId == action.message.oId }
                if (current == null || current.unavailable || current.redPacket != action.message.redPacket || current.authorId != action.message.authorId) {
                    setError("红包已变更，请重新确认")
                } else packets.claimGesture(current, action.gesture, action.acceptLoss)
            }
            is ChatAction.ConfirmHeartbeatRisk -> packets.confirmHeartbeatRisk(action.hideWarning)
            ChatAction.CancelHeartbeatRisk -> packets.cancelHeartbeatRisk()
            ChatAction.ClearRedPacketResult -> packets.closeDetail()
            ChatAction.ClearRedPacketJumpTarget -> _state.update { it.copy(redPacketJumpTargetId = null) }
        }
    }

    fun setPluginScene(scene: String) {
        val token = sceneToken ?: pluginManager.acquireSceneToken(sessionHandle).also { sceneToken = it }
        pluginManager.setSceneFor(token, scene)
    }

    fun releasePluginScene() {
        sceneToken?.let(pluginManager::releaseSceneToken)
        sceneToken = null
    }

    fun setPluginSystemMessageHandler(shouldFollowBottom: () -> Boolean) {
        sceneToken?.let { token ->
            pluginManager.setSystemMessageHandler(token) { text ->
                val msg = ChatRoomMessage(oId = "plugin:${UUID.randomUUID()}", userName = "__plugin__", content = text, time = System.currentTimeMillis().toString(), contentKind = ChatContentKind.System)
                timeline.system(msg)
                if (shouldFollowBottom()) followMessageId = msg.oId
            }
        }
    }

    fun emitPluginToolbarAction(entry: PluginToolbarEntry, actionId: String) {
        sceneToken?.let { pluginManager.emitToolbarAction(it, entry.pluginId, entry.id, actionId) }
    }

    fun emitPluginMenuAction(action: PluginMenuAction, message: ChatRoomMessage) {
        val token = sceneToken ?: return
        val row = rawMessages.value.firstOrNull { it.oId == message.oId && !it.unavailable && !currentFilters.blocksChatMessage(it) } ?: return
        pluginManager.emitMenuAction(token, action.pluginId, action.id, action.scene, row.toPluginJson("menuAction"))
    }

    fun connectRealtime(
        shouldBlockMessage: (ChatRoomMessage) -> Boolean,
        isRoomVisible: () -> Boolean,
        shouldFollowBottom: () -> Boolean,
    ) {
        realtimeConnectConfig = RealtimeConnectConfig(
            shouldBlockMessage = shouldBlockMessage,
            isRoomVisible = isRoomVisible,
            shouldFollowBottom = shouldFollowBottom,
        )
        if (chatEventJob?.isActive == true) return
        chatEventJob = scope.launch {
            RealtimeConnectionManager.chatEvents(sessionHandle).collect { event ->
                handleChatEvent(event)
            }
        }
        snapshotJob?.cancel()
        snapshotJob = scope.launch {
            RealtimeConnectionManager.roomState(sessionHandle).collect { snapshot ->
                applySnapshot(snapshot)
            }
        }
    }

    private fun handleChatEvent(event: ChatRoomEvent) {
        val config = realtimeConnectConfig ?: return
        when (event) {
            is ChatRoomEvent.Message -> {
                val m = event.message
                val id = m.oId.trimStart('0')
                val newer = event.created && (id.length > lastCreatedId.length || id.length == lastCreatedId.length && id > lastCreatedId)
                if (newer) lastCreatedId = id
                val visible = newer && !m.unavailable && config.isRoomVisible() && !config.shouldBlockMessage(m)
                val pending = pendingEcho
                if (event.created && newer && pending != null && pending.boundId == null &&
                    (m.authorId == userId || m.userName.equals(currentUsername, ignoreCase = true)) &&
                    (m.content == pending.sentContent || m.content == pending.displayContent)) {
                    pending.boundId = m.oId
                    timeline.bindEcho(pending.localId, m.oId)
                }
                if (visible && !timeline.inContext && config.shouldFollowBottom()) followMessageId = m.oId
                timeline.event(m, event.created)
                if (visible && (timeline.inContext || !config.shouldFollowBottom()) && m.authorId != userId) {
                    _state.update { it.copy(unreadNewMessages = it.unreadNewMessages + 1) }
                }
            }
            is ChatRoomEvent.Revoke -> timeline.remove(event.messageId)
            is ChatRoomEvent.Reaction -> timeline.update(event.update.messageId) { it.copy(reactionSummary = event.update.summary, currentUserReaction = event.update.actorReaction, reactionsUnavailable = event.unavailable) }
            is ChatRoomEvent.RedPacketStatus -> {
                val u = event.update
                timeline.update(u.messageId) { m ->
                    val p = m.redPacket
                    if (p == null || p.got > u.got) m else m.copy(redPacket = p.copy(got = u.got, count = u.count, finished = u.got >= u.count, openable = p.openable && u.got < u.count))
                }
                if (u.got < u.count) _state.update { it.copy(redPacketJumpTargetId = u.messageId) }
            }
            is ChatRoomEvent.DiscussChanged -> timeline.system(ChatRoomMessage("discuss:${event.revision}", "__system__", content = "话题已更改：${event.topic}", time = System.currentTimeMillis().toString(), contentKind = ChatContentKind.System))
            is ChatRoomEvent.Barrage -> if (!config.shouldBlockMessage(event.message)) _state.update { it.copy(barrages = (it.barrages + event.message.toBarrageUiModel(System.currentTimeMillis())).takeLast(20)) }
            is ChatRoomEvent.Presence -> timeline.system(ChatRoomMessage("custom:${event.id}", event.username, userAvatarURL = event.avatarUrl.orEmpty(), content = event.text, time = event.createdAt.toString(), contentKind = ChatContentKind.System))
        }
    }

    fun setPresence(visible: Boolean) {
        RealtimeConnectionManager.setRoomPresence(sessionHandle, visible)
    }

    fun setPollingActive(active: Boolean) {
        if (pollingActive == active) return
        pollingActive = active
        if (active) {
            startLivenessPolling()
        } else {
            livenessPollingJob?.cancel()
            livenessPollingJob = null
        }
    }

    fun disconnectRealtime(markPaused: Boolean = true) {
        chatEventJob?.cancel()
        chatEventJob = null
        snapshotJob?.cancel()
        snapshotJob = null
        if (markPaused && !_state.value.isLoading) {
            updateConnectionStatus(RealtimeStatus.Disconnected, "聊天室实时连接已暂停")
        }
    }

    private var reconnectJob: Job? = null

    fun reconnectRealtime() {
        if (reconnectJob?.isActive == true) return
        if (!RealtimeConnectionManager.prepareRoomReconnect(sessionHandle)) {
            val reason = "当前会话未连接聊天室"
            setError(reason)
            emitEffect(ChatEffect.ShowError(reason))
            return
        }
        updateConnectionStatus(RealtimeStatus.Connecting, "正在重新连接聊天室")
        emitEffect(ChatEffect.ShowMessage("正在重新连接聊天室…"))
        reconnectJob = scope.launch {
            delay(RealtimeLeaveGraceMs)
            if (!RealtimeConnectionManager.reconnectRoom(sessionHandle)) {
                val reason = "当前会话未连接聊天室"
                setError(reason)
                emitEffect(ChatEffect.ShowError(reason))
                return@launch
            }
            refreshHistory(onFailure = { emitEffect(ChatEffect.ShowError(it)) })
        }
    }

    fun close() {
        pollingActive = false
        chatEventJob?.cancel()
        chatEventJob = null
        snapshotJob?.cancel()
        snapshotJob = null
        presenceJob?.cancel()
        presenceJob = null
        livenessPollingJob?.cancel()
        livenessPollingJob = null
        renderJob?.cancel()
        renderJob = null
        redPacketMembershipJob?.cancel()
        releasePluginScene()
        scope.cancel()
    }

    private fun startLivenessPolling() {
        if (!pollingActive) return
        livenessPollingJob?.cancel()
        livenessPollingJob = scope.launch {
            while (true) {
                try {
                    val value = RoomMessagesNative::liveness.read(sessionHandle).getDouble("value")
                    _state.update { it.copy(liveness = value) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _state.update { it.copy(liveness = null) }
                }
                delay(ChatLivenessSyncIntervalMs)
            }
        }
    }

    fun clearError() {
        _legacyComposerState.update { it.copy(error = null) }
        _state.update { it.copy(error = null) }
    }

    fun setQuote(quote: ChatQuote?) {
        _legacyComposerState.update {
            it.copy(
                quote = quote,
                focusInputAfterQuote = quote != null,
            )
        }
    }

    private var favoriteLookup: Job? = null

    fun favoriteEmoji(url: String) {
        val link = url.trim().takeIf(String::isNotEmpty) ?: return
        favoriteLookup?.cancel()
        _legacyComposerState.update { it.copy(favoriteEmojiUrl = link, isFavoritingEmoji = true, emojiPackError = null) }
        syncErrorFromLegacy()
        favoriteLookup = scope.launch {
            try {
                val groups = MediaEmojiRepository(sessionHandle).groups()
                _legacyComposerState.update { it.copy(emojiGroups = groups, isFavoritingEmoji = false) }
                syncErrorFromLegacy()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _legacyComposerState.update { it.copy(emojiPackError = e.roomReason(), isFavoritingEmoji = false) }
                syncErrorFromLegacy()
            }
        }
    }

    fun dismissFavoriteEmoji() {
        favoriteLookup?.cancel()
        _legacyComposerState.update { it.copy(favoriteEmojiUrl = null, isFavoritingEmoji = false) }
        syncErrorFromLegacy()
    }

    fun confirmFavoriteEmoji(groupId: String, name: String) {
        val current = _legacyComposerState.value
        val link = current.favoriteEmojiUrl ?: return
        val target = groupId.trim().takeIf(String::isNotBlank) ?: return
        if (current.isFavoritingEmoji) return
        _legacyComposerState.update { it.copy(isFavoritingEmoji = true) }
        syncErrorFromLegacy()
        writes.start(
            "收藏表情",
            { h, payload ->
                val body = JSONObject(payload)
                MediaLibraryNative.addImage(h, body.opt("group") as? String, body.getString("url"), body.getString("key"))
            },
            roomBody("url" to link, "group" to target, "name" to name.trim().takeIf(String::isNotBlank)),
        ) { receipt ->
            if (receipt != null) {
                _legacyComposerState.update { it.copy(favoriteEmojiUrl = null, isFavoritingEmoji = false) }
                syncErrorFromLegacy()
                emitEffect(ChatEffect.ShowMessage("已收藏到表情包"))
                loadEmojiGroups()
            } else {
                _legacyComposerState.update { it.copy(isFavoritingEmoji = false) }
                syncErrorFromLegacy()
            }
        }
    }

    private var emojiJob: Job? = null

    fun refreshEmojiGroups() = loadEmojiGroups()

    private fun loadEmojiGroups() {
        emojiJob?.cancel()
        _legacyComposerState.update { it.copy(isLoadingEmojiPack = true, emojiPackError = null) }
        syncErrorFromLegacy()
        emojiJob = scope.launch {
            try {
                val groups = MediaEmojiRepository(sessionHandle).groups()
                val first = groups.firstOrNull()?.id?.takeIf(String::isNotBlank)
                _legacyComposerState.update { it.copy(emojiGroups = groups, isLoadingEmojiPack = first != null) }
                syncErrorFromLegacy()
                if (first != null) loadEmojiGroup(first)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _legacyComposerState.update { it.copy(emojiPackError = e.roomReason(), isLoadingEmojiPack = false) }
                syncErrorFromLegacy()
            }
        }
    }

    private fun selectEmojiGroup(groupId: String) {
        val current = _legacyComposerState.value
        if (groupId.isBlank()) return
        if (groupId == current.selectedEmojiGroupId && !current.isLoadingEmojiPack) return
        loadEmojiGroup(groupId)
    }

    private fun loadEmojiGroup(groupId: String) {
        if (groupId.isBlank()) return
        emojiJob?.cancel()
        _legacyComposerState.update { it.copy(selectedEmojiGroupId = groupId, isLoadingEmojiPack = true, emojiPackError = null) }
        syncErrorFromLegacy()
        emojiJob = scope.launch {
            try {
                val items = MediaEmojiRepository(sessionHandle).items(groupId)
                    .sortedWith(compareByDescending<EmojiItemView> { it.sort }.thenByDescending { it.id.toLongOrNull() ?: 0L })
                _legacyComposerState.update { it.copy(emojiItems = items, isLoadingEmojiPack = false) }
                syncErrorFromLegacy()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _legacyComposerState.update { it.copy(emojiPackError = e.roomReason(), isLoadingEmojiPack = false) }
                syncErrorFromLegacy()
            }
        }
    }

    private fun pickEmoji(name: String, url: String) {
        val label = name.ifBlank { "表情" }
        replaceDraft(appendDraftBlock(_legacyComposerState.value.input, "![$label]($url)"))
    }

    fun changeCursor(position: Int) {
        _legacyComposerState.update { it.copy(cursorPosition = position) }
    }

    fun clearCursorRequest() {
        if (_legacyComposerState.value.cursorRequest == null) return
        _legacyComposerState.update { it.copy(cursorRequest = null) }
    }

    fun clearFocusInputRequest() {
        _legacyComposerState.update { it.copy(focusInputAfterQuote = false) }
    }

    fun openAttachmentPanel() {
        _legacyComposerState.update { it.copy(attachmentPanelOpen = true, emojiPanelOpen = false) }
        syncErrorFromLegacy()
    }

    fun closeAttachmentPanel() {
        _legacyComposerState.update { it.copy(attachmentPanelOpen = false) }
        syncErrorFromLegacy()
    }

    fun locateMessage(oId: String, request: Int) {
        followMessageId = null
        timeline.locate(oId, request)
    }

    fun clearLocateMessage(request: Int) = timeline.releaseLocate(request)

    fun confirmLocation(request: Int) = timeline.confirmLocation(request)

    fun locationTimedOut(request: Int) = timeline.locationTimedOut(request)

    fun resumeLatest() {
        if (timeline.inContext) timeline.latest()
    }

    fun refreshHistory(
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {},
    ) {
        val before = snapshotVersion.value
        if (!RealtimeConnectionManager.refreshRoom(sessionHandle)) {
            _state.update { it.copy(isLoading = false) }
            val reason = "当前会话未连接聊天室"
            setError(reason)
            onFailure(reason)
            return
        }
        if (!_state.value.historyLoaded) _state.update { it.copy(isLoading = true) }
        scope.launch {
            val refreshed = withTimeoutOrNull(12_000) { snapshotVersion.first { it > before } }
            if (refreshed == null) {
                val reason = "刷新超时，请检查网络后重试"
                _state.update { it.copy(isLoading = false) }
                setError(reason)
                onFailure(reason)
            } else {
                val failure = _state.value.error
                if (failure != null && rawMessages.value.isEmpty()) onFailure(failure) else onSuccess()
            }
        }
    }

    fun loadMoreHistory(later: Boolean, done: (HistoryResult) -> Unit) = timeline.more(later, done)

    private val snapshotVersion = MutableStateFlow(0L)

    private fun applySnapshot(snapshot: ChatRoomSnapshot) {
        timeline.snapshot(snapshot)
        _state.update {
            it.copy(
                isLoading = !snapshot.initialized && snapshot.error == null,
                historyLoaded = snapshot.initialized,
                error = snapshot.error ?: if (snapshot.initialized) _legacyComposerState.value.error else it.error,
                connection = it.connection.copy(
                    status = snapshot.status.toChatConnectionStatus(),
                    label = snapshot.label,
                    nodeName = snapshot.nodeName,
                    topic = snapshot.topic,
                    onlineCount = snapshot.onlineCount.toLong(),
                    onlineUsers = snapshot.onlineUsers,
                ),
            )
        }
        if (snapshot.version > snapshotVersion.value) snapshotVersion.value = snapshot.version
    }

    private fun updateConnectionStatus(status: RealtimeStatus, label: String) {
        _state.update {
            it.copy(
                connection = it.connection.copy(
                    status = status.toChatConnectionStatus(),
                    label = label,
                ),
            )
        }
    }

    private fun RealtimeStatus.toChatConnectionStatus(): ChatConnectionStatus = when (this) {
        RealtimeStatus.Connecting -> ChatConnectionStatus.Connecting
        RealtimeStatus.Connected -> ChatConnectionStatus.Connected
        RealtimeStatus.Reconnecting -> ChatConnectionStatus.Reconnecting
        RealtimeStatus.Failed -> ChatConnectionStatus.Failed
        RealtimeStatus.Disconnected -> ChatConnectionStatus.Disconnected
    }

    private fun reconcileReceipt(id: String) {
        timeline.reconcile(id) { refreshHistory() }
    }

    private fun sendText(action: ChatAction.SendText) {
        val content = action.content
        fun finish(success: Boolean) = action.finished(action.attempt, success)
        val draft = _legacyComposerState.value
        if (draft.isSending || writes.busy) {
            setError("请先处理未决操作")
            return finish(false)
        }
        val refs = draft.attachments.syncReferences(content)
        if (content.isBlank() && draft.quote == null && !refs.hasSendableAttachment) return finish(false)
        _legacyComposerState.update { it.copy(isSending = true) }
        scope.launch {
            var echo: PendingEcho? = null
            try {
                uploadQueue.awaitSettled(sessionHandle, refs.pendingUploadIds)
                val settled = refs.syncFrom(uploadQueue.uploads(sessionHandle).value)
                require(settled.items.none { it.referenced && it.status != AttachmentUpload.Status.Done }) { "请先处理上传失败的附件" }
                val sentContent = settled.resolve(content)
                val displayContent = draft.quote?.appendTo(sentContent) ?: sentContent
                val localId = timeline.echo(
                    ChatRoomMessage(
                        oId = "",
                        userName = currentUsername,
                        userNickname = selfNickname,
                        userAvatarURL = selfAvatarUrl,
                        content = displayContent,
                        time = System.currentTimeMillis().toString(),
                        client = AppClientTag,
                        appearance = echoAppearance(),
                        authorId = userId,
                    ),
                )
                val created = PendingEcho(localId, sentContent, displayContent)
                pendingEcho = created
                echo = created
                followMessageId = localId
                refreshRenderModel()
                writes.start(
                    "发送消息",
                    RoomMessagesNative::prepareMessage,
                    roomBody("content" to sentContent, "replyTo" to draft.quote?.messageId, "client" to AppClientTag),
                    true,
                ) { receipt ->
                    val id = receipt?.optString("id")?.takeIf { it.isNotBlank() }
                    finish(receipt != null)
                    if (pendingEcho === created) {
                        if (id == null) {
                            timeline.dropEcho(created.localId)
                            if (followMessageId == created.localId) followMessageId = null
                        } else {
                            timeline.bindEcho(created.localId, id)
                        }
                        pendingEcho = null
                    }
                    _legacyComposerState.update { now ->
                        if (receipt != null && now.input == draft.input && now.quote == draft.quote && now.attachments.allUploadIds == refs.allUploadIds) {
                            uploadQueue.remove(sessionHandle, refs.allUploadIds)
                            now.copy(input = "", quote = null, attachments = ComposerAttachments(), cursorPosition = 0, inputResetKey = now.inputResetKey + 1, isSending = false)
                        } else {
                            now.copy(isSending = false)
                        }
                    }
                    if (id != null) {
                        if (_renderModel.value.visibleMessages.none { it.oId == id }) followMessageId = id
                        reconcileReceipt(id)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                finish(false)
                echo?.let { if (pendingEcho === it) { timeline.dropEcho(it.localId); pendingEcho = null } }
                _legacyComposerState.update { it.copy(isSending = false) }
                setError(e.roomReason())
            }
        }
    }

    private fun echoAppearance(): ChatAppearanceSnapshot {
        val base = _state.value.chatAppearance.current ?: selfAppearance ?: ChatAppearanceSnapshot()
        val published = publishedBubbles[base.bubbleId] ?: return base
        return base.copy(bubbleRevision = published.revision, bubbleStyleJson = published.style)
    }

    private fun openBarragerComposer() {
        _legacyComposerState.update { it.copy(attachmentPanelOpen = false, emojiPanelOpen = false) }
        syncErrorFromLegacy()
        _state.update {
            it.copy(
                barrageComposer = it.barrageComposer.copy(
                    open = true,
                    error = null,
                    isLoadingCost = it.barrageComposer.costLabel == "发送弹幕会消耗积分",
                ),
            )
        }
        loadBarragerCost()
    }

    private fun dismissBarragerComposer() {
        _state.update {
            if (it.barrageComposer.isSending) it else it.copy(barrageComposer = it.barrageComposer.copy(open = false, error = null))
        }
    }

    private fun changeBarragerContent(value: String) {
        _state.update {
            it.copy(
                barrageComposer = it.barrageComposer.copy(
                    input = value.take(MaxBarragerLength),
                    error = null,
                ),
            )
        }
    }

    private fun loadBarragerCost() {
        _state.update { it.copy(barrageComposer = it.barrageComposer.copy(isLoadingCost = true)) }
        scope.launch {
            try {
                val price = RoomMessagesNative::barragePrice.read(sessionHandle)
                val label = "消耗 ${price.getLong("amount")} ${price.getString("unit")}"
                _state.update { it.copy(barrageComposer = it.barrageComposer.copy(costLabel = label, isLoadingCost = false)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(barrageComposer = it.barrageComposer.copy(isLoadingCost = false, costLabel = "费用未核实", error = e.roomReason())) }
            }
        }
    }

    private fun sendBarrager() {
        val draft = _state.value.barrageComposer
        if (draft.isSending || !draft.costLabel.startsWith("消耗 ") || draft.input.isBlank()) return
        _state.update { it.copy(barrageComposer = it.barrageComposer.copy(isSending = true, open = false)) }
        writes.start("发送付费弹幕", RoomMessagesNative::prepareBarrage, roomBody("content" to draft.input.trim(), "color" to DefaultBarragerColor), true) { receipt ->
            _state.update { it.copy(barrageComposer = it.barrageComposer.copy(isSending = false, open = receipt == null, input = if (receipt == null) draft.input else "")) }
            if (receipt != null) emitEffect(ChatEffect.ShowMessage("弹幕已受理，费用 ${receipt.optLong("cost")} ${receipt.optString("unit", "积分")}"))
        }
    }

    private fun clearBarrager(id: String) {
        _state.update { state ->
            state.copy(barrages = state.barrages.filterNot { it.id == id })
        }
    }

    private fun pickAttachment(uri: android.net.Uri, isVideo: Boolean) {
        val current = _legacyComposerState.value
        val (nextAttachments, nextInput, nextCursor) = dev.fishpi.mobile.data.UploadSession(sessionHandle, uploadQueue)
            .attach(current.attachments, current.input, current.cursorPosition, uri, isVideo)
        _legacyComposerState.update {
            it.copy(
                input = nextInput,
                cursorPosition = nextCursor,
                cursorRequest = nextCursor,
                attachments = nextAttachments,
                focusInputAfterQuote = true,
                inputResetKey = it.inputResetKey + 1,
            )
        }
        syncErrorFromLegacy()
    }

    private fun removeAttachment(index: Int) {
        val current = _legacyComposerState.value
        val removed = current.attachments.items.firstOrNull { it.index == index } ?: return
        val (nextAttachments, nextInput) = current.attachments.removeAt(current.input, index)
        uploadQueue.remove(sessionHandle, removed.uploadId)
        _legacyComposerState.update {
            it.copy(
                input = nextInput,
                attachments = nextAttachments,
                inputResetKey = it.inputResetKey + 1,
            )
        }
        syncErrorFromLegacy()
    }

    private fun retryAttachment(index: Int) {
        val target = _legacyComposerState.value.attachments.items.firstOrNull { it.index == index } ?: return
        uploadQueue.retry(sessionHandle, target.uploadId)
    }

    private fun observeAttachmentUploads() {
        scope.launch {
            uploadQueue.stream(sessionHandle).collect { uploads ->
                val current = _legacyComposerState.value
                if (current.attachments.isEmpty) return@collect
                val synced = current.attachments.syncFrom(uploads)
                if (synced == current.attachments) return@collect
                _legacyComposerState.update { it.copy(attachments = synced) }
                syncErrorFromLegacy()
                synced.items
                    .filter { it.status == AttachmentUpload.Status.Failed && it.error != null }
                    .forEach { failed ->
                        if (current.attachments.items.firstOrNull { it.index == failed.index }?.status != AttachmentUpload.Status.Failed) {
                            emitEffect(ChatEffect.ShowError("图${failed.index} 上传失败：${failed.error}"))
                        }
                    }
            }
        }
    }

    private fun toggleEmoji() {
        val targetOpen = !_legacyComposerState.value.emojiPanelOpen
        _legacyComposerState.update {
            it.copy(
                emojiPanelOpen = targetOpen,
                attachmentPanelOpen = if (targetOpen) false else it.attachmentPanelOpen,
            )
        }
        syncErrorFromLegacy()
        if (targetOpen && _legacyComposerState.value.emojiGroups.isEmpty()) loadEmojiGroups()
    }

    private fun openEmojiPanel() {
        if (!_legacyComposerState.value.emojiPanelOpen) toggleEmoji()
    }

    private fun closeEmojiPanel() {
        _legacyComposerState.update { it.copy(emojiPanelOpen = false) }
        syncErrorFromLegacy()
    }

    private var mentionJob: Job? = null

    private fun searchMention() {
        val state = _legacyComposerState.value
        val target = extractAtQuery(state.input)
        if (target == null && state.atAnchor == null) return
        mentionJob?.cancel()
        val anchor = target?.first
        val query = target?.second
        _legacyComposerState.update {
            it.copy(
                atAnchor = anchor,
                atQuery = query,
                atLoading = target != null,
                atError = null,
                atCandidates = emptyList(),
            )
        }
        if (target == null) return
        mentionJob = scope.launch {
            delay(220)
            try {
                val users = RoomMessagesNative::mentions.read(sessionHandle, roomBody("prefix" to query))
                    .getJSONArray("list")
                    .mapObjects { AtUserCandidate(it.getString("name"), it.optString("avatar"), it.optString("nickname")) }
                    .filter { it.userName.isNotBlank() }
                    .distinctBy { it.userName }
                _legacyComposerState.update {
                    if (it.atQuery == query && it.atAnchor == anchor) it.copy(atCandidates = users, atLoading = false, atError = null) else it
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _legacyComposerState.update {
                    if (it.atQuery == query && it.atAnchor == anchor) {
                        it.copy(atCandidates = emptyList(), atLoading = false, atError = "搜索用户失败，请稍后重试")
                    } else {
                        it
                    }
                }
            }
        }
    }

    private fun pickMention(username: String) {
        val state = _legacyComposerState.value
        val anchor = state.atAnchor ?: return
        if (state.atCandidates.none { it.userName == username } || extractAtQuery(state.input) != (anchor to state.atQuery)) return
        val input = state.input.take(anchor) + "@$username "
        mentionJob?.cancel()
        _legacyComposerState.update {
            it.copy(
                input = input, attachments = it.attachments.syncReferences(input),
                atAnchor = null, atQuery = null, atCandidates = emptyList(), atLoading = false, atError = null,
            )
        }
        syncErrorFromLegacy()
    }

    private fun reactToMessage(message: ChatRoomMessage, value: String) {
        if (!message.oId.all(Char::isDigit) || message.unavailable || value.isBlank()) return
        val row = rawMessages.value.firstOrNull { it.oId == message.oId && !it.unavailable && !it.reactionsUnavailable } ?: return
        writes.start("修改表态", RoomMessagesNative::reaction, roomBody("id" to row.oId, "value" to value.takeUnless { it == row.currentUserReaction })) { receipt ->
            if (receipt != null) reconcileReceipt(row.oId)
        }
    }

    private fun revokeMessage(message: ChatRoomMessage) {
        if ((message.authorId != userId && !canRevokeOthers) || !message.oId.all(Char::isDigit) || message.unavailable || message.contentKind == ChatContentKind.RedPacket) return
        writes.start("撤回消息", RoomMessagesNative::withdraw, roomBody("id" to message.oId)) { receipt ->
            if (receipt != null) {
                if (receipt.getBoolean("removed")) timeline.remove(receipt.getString("id")) else refreshHistory()
                emitEffect(ChatEffect.ShowMessage("撤回回执：扣除 ${receipt.getLong("cost")} 积分"))
            }
        }
    }

    private fun repeatMessage(message: ChatRoomMessage) {
        val text = message.repeatableDraftContent()
        if (text.isBlank() || message.unavailable) return
        writes.start("复读消息", RoomMessagesNative::prepareMessage, roomBody("content" to text, "client" to AppClientTag), true) { receipt ->
            receipt?.getString("id")?.let(::reconcileReceipt)
        }
    }

    private fun setTopic(topic: String) {
        writes.start("更改付费话题", RoomMessagesNative::prepareTopic, roomBody("text" to topic.trim()), true) { receipt ->
            if (receipt != null) {
                emitEffect(ChatEffect.ShowMessage("话题改动已受理，费用 ${receipt.getLong("cost")} 积分"))
                refreshHistory()
            }
        }
    }

    private fun loadChatAppearance() {
        if (_state.value.chatAppearance.isSaving) return
        _state.update { it.copy(chatAppearance = it.chatAppearance.withPhase(ChatAppearancePhase.Loading, null)) }
        scope.launch {
            try {
                val snapshot = appearanceRepository.equipped()
                selfAppearance = snapshot
                _state.update {
                    it.copy(
                        chatAppearance = it.chatAppearance.copy(
                            current = snapshot,
                            bubbleId = snapshot.bubbleId,
                            frameId = snapshot.frameId,
                        ).withPhase(ChatAppearancePhase.Editing, null),
                    )
                }
                attempt { appearanceRepository.bubbles() }.onSuccess { list -> publishedBubbles = list.associateBy { bubble -> bubble.id } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(chatAppearance = it.chatAppearance.withPhase(ChatAppearancePhase.Editing, e.appearanceMessage())) }
            }
        }
    }

    private fun selectChatBubble(bubbleId: String) {
        _state.update { state ->
            val appearance = state.chatAppearance
            if (appearance.isSaving) state else state.copy(chatAppearance = appearance.copy(bubbleId = bubbleId, error = null))
        }
    }

    private fun selectChatFrame(frameId: String) {
        _state.update { state ->
            val appearance = state.chatAppearance
            if (appearance.isSaving) state else state.copy(chatAppearance = appearance.copy(frameId = frameId, error = null))
        }
    }

    private fun saveChatAppearance() {
        val appearance = _state.value.chatAppearance
        if (appearance.isSaving || appearance.current == null) return
        val bubble = appearance.bubbleId
        val frame = appearance.frameId
        if (appearance.current.bubbleId == bubble && appearance.current.frameId == frame) {
            _state.update { it.copy(chatAppearance = it.chatAppearance.withPhase(ChatAppearancePhase.Synced, null)) }
            return
        }
        _state.update { it.copy(chatAppearance = it.chatAppearance.withPhase(ChatAppearancePhase.Submitting, null)) }
        scope.launch {
            try {
                appearanceRepository.equip(bubble, frame)
                _state.update { it.copy(chatAppearance = it.chatAppearance.withPhase(ChatAppearancePhase.Verifying, null)) }
                val actual = appearanceRepository.equipped()
                selfAppearance = actual
                if (actual.bubbleId == bubble && actual.frameId == frame) {
                    _state.update {
                        it.copy(
                            chatAppearance = it.chatAppearance.copy(current = actual).withPhase(ChatAppearancePhase.Synced, null),
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            chatAppearance = it.chatAppearance.copy(current = actual).withPhase(ChatAppearancePhase.Editing, "当前有效装备与选择不同，请核对权益。"),
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(chatAppearance = it.chatAppearance.withPhase(ChatAppearancePhase.Editing, e.appearanceMessage())) }
            }
        }
    }

    private var shopLoad: Job? = null

    private fun loadAppearanceShop() {
        val purchase = _state.value.appearanceShop.purchase
        if (shopLoad?.isActive == true || purchase is AppearancePurchaseUiState.Submitting ||
            (purchase is AppearancePurchaseUiState.Review && purchase.checking)) return
        _state.update { it.copy(appearanceShop = it.appearanceShop.copy(phase = AppearanceShopPhase.Loading)) }
        shopLoad = scope.launch {
            val items = attempt { appearanceRepository.catalog() }
            val bubbles = attempt { appearanceRepository.bubbles() }
            bubbles.onSuccess { list -> publishedBubbles = list.associateBy { bubble -> bubble.id } }
            val inventory = attempt { appearanceRepository.inventory() }
            val membership = attempt { appearanceRepository.membership() }
            val journal = attempt { appearanceRepository.pending() }
            val pending = journal.getOrNull()
            _state.update { state ->
                val review = if (journal.isFailure) {
                    state.appearanceShop.purchase
                } else if (pending == null) {
                    state.appearanceShop.purchase?.takeUnless { it is AppearancePurchaseUiState.Review }
                } else {
                    (state.appearanceShop.purchase as? AppearancePurchaseUiState.Review)?.takeIf { it.key == pending.key }
                        ?: AppearancePurchaseUiState.Review(pending.quote, pending.key, pending.previousExpiry, "上一笔购买没有可确认的回执，请核对库存。")
                }
                state.copy(
                    appearanceShop = AppearanceShopUiState(
                        phase = if (items.isFailure) AppearanceShopPhase.Failed else AppearanceShopPhase.Ready,
                        items = items.getOrDefault(emptyList()),
                        bubbles = bubbles.getOrDefault(emptyList()),
                        bubblesError = bubbles.appearanceError(),
                        inventory = inventory.getOrNull(),
                        inventoryError = inventory.appearanceError(),
                        membership = membership.getOrNull(),
                        membershipError = membership.appearanceError(),
                        error = items.appearanceError(),
                        journalError = journal.appearanceError(),
                        purchase = review,
                    ),
                )
            }
        }
    }

    private fun confirmAppearancePurchase(quote: dev.fishpi.mobile.domain.appearance.AppearanceQuote) {
        val shop = _state.value.appearanceShop
        if (shop.purchase != null) return
        val productId = quote.productId
        val sku = shop.items.singleOrNull { it.id == productId && it.enabled }
        if (shop.phase != AppearanceShopPhase.Ready || shop.journalError != null || sku == null || quote !in sku.quotes) {
            _state.update { it.copy(appearanceShop = it.appearanceShop.copy(purchase =
                AppearancePurchaseUiState.Declined(quote, "当前无法确认这份报价，未提交购买。请刷新后重新选择。"))) }
            return
        }
        val stock = shop.inventory
        if (stock == null) {
            setError("尚未读取库存，请刷新权益后再试")
            return
        }
        if (stock.balance < quote.points) {
            _state.update { it.copy(appearanceShop = it.appearanceShop.copy(purchase = AppearancePurchaseUiState.Declined(quote, "积分不足，无法购买。"))) }
            return
        }
        _state.update { it.copy(appearanceShop = it.appearanceShop.copy(purchase = AppearancePurchaseUiState.Submitting(quote))) }
        val previous = stock.expiry(productId)
        scope.launch {
            val result = attempt { appearanceRepository.purchase(quote, previous) }
            val next = when (val outcome = result.getOrNull()) {
                is PurchaseOutcome.Confirmed -> {
                    if (sku.kind == "bubble") selectChatBubble(sku.styleId) else selectChatFrame(sku.styleId)
                    AppearancePurchaseUiState.Confirmed(quote, outcome.receipt)
                }
                is PurchaseOutcome.Declined -> AppearancePurchaseUiState.Declined(quote, outcome.message)
                is PurchaseOutcome.Review -> with(outcome.pending) { AppearancePurchaseUiState.Review(this.quote, key, previousExpiry, outcome.message) }
                null -> AppearancePurchaseUiState.Declined(quote, "无法建立本地核对记录；未提交购买。${result.appearanceError().orEmpty()}")
            }
            _state.update { it.copy(appearanceShop = it.appearanceShop.copy(purchase = next)) }
            if (next is AppearancePurchaseUiState.Confirmed) loadAppearanceShop()
        }
    }

    private fun retryAppearancePurchase() {
        when (_state.value.appearanceShop.purchase) {
            is AppearancePurchaseUiState.Review -> checkAppearancePurchase()
            else -> loadAppearanceShop()
        }
    }

    private fun checkAppearancePurchase() {
        val review = _state.value.appearanceShop.purchase as? AppearancePurchaseUiState.Review ?: return
        if (review.checking || _state.value.appearanceShop.isLoading) return
        if (appearanceRepository.isRunning(review.key)) {
            _state.update { it.copy(appearanceShop = it.appearanceShop.copy(purchase = review.copy(reason = "订单正在提交，请稍后再核对。"))) }
            return
        }
        _state.update { it.copy(appearanceShop = it.appearanceShop.copy(purchase = review.copy(checking = true))) }
        scope.launch {
            val latest = attempt { appearanceRepository.inventory() }
            _state.update {
                if ((it.appearanceShop.purchase as? AppearancePurchaseUiState.Review)?.key != review.key) return@update it
                it.copy(
                    appearanceShop = it.appearanceShop.copy(
                        inventory = latest.getOrNull(),
                        inventoryError = latest.appearanceError(),
                        purchase = review.copy(
                            checking = false,
                            inventory = latest.getOrNull(),
                            reason = latest.appearanceError() ?: "以下是服务端当前权益；库存不等同于本单回执。",
                        ),
                    ),
                )
            }
        }
    }

    private fun dismissAppearancePurchase() {
        when (val purchase = _state.value.appearanceShop.purchase) {
            null -> Unit
            is AppearancePurchaseUiState.Review -> {
                if (purchase.inventory == null || purchase.checking || _state.value.appearanceShop.isLoading) return
                _state.update { it.copy(appearanceShop = it.appearanceShop.copy(purchase = purchase.copy(checking = true))) }
                scope.launch {
                    val acknowledged = attempt { appearanceRepository.acknowledge(purchase.key) }
                    _state.update {
                        it.copy(
                            appearanceShop = it.appearanceShop.copy(
                                purchase = if (acknowledged.isSuccess) null else purchase.copy(reason = acknowledged.appearanceError().orEmpty()),
                            ),
                        )
                    }
                }
            }
            is AppearancePurchaseUiState.Submitting -> Unit
            else -> _state.update { it.copy(appearanceShop = it.appearanceShop.copy(purchase = null)) }
        }
    }

    private fun openRedPacketComposer() {
        updateInteraction { it.copy(attachmentPanelOpen = false, redPacketComposerOpen = true) }
        _legacyComposerState.update { it.copy(attachmentPanelOpen = false) }
        syncErrorFromLegacy()
        packets.loadTypes()
        loadRedPacketBalance()
        loadRedPacketMembership()
    }

    private fun dismissRedPacketComposer() {
        updateInteraction { if (it.isSendingRedPacket) it else it.copy(redPacketComposerOpen = false) }
    }

    private fun changeRedPacketType(value: String) {
        updateInteraction { if (value in it.packetTypes && !it.isSendingRedPacket) it.withPacketType(value) else it }
    }

    private fun loadRedPacketBalance() {
        scope.launch {
            try {
                val result = RoomMessagesNative::balance.read(sessionHandle)
                updateInteraction { it.copy(redPacketBalance = result.takeUnless { it.isNull("balance") }?.getLong("balance")) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e.roomReason())
            }
        }
    }

    private fun loadRedPacketMembership() {
        if (redPacketMembershipJob?.isActive == true) return
        redPacketMembershipJob = scope.launch {
            try {
                val status = appearanceRepository.membership()
                updateInteraction { it.copy(redPacketMembershipActive = status.active, redPacketMembershipKnown = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateInteraction { it.copy(redPacketMembershipKnown = false, redPacketMembershipActive = null) }
            }
        }
    }

    private fun updateInteraction(transform: (ChatLegacyInteractionState) -> ChatLegacyInteractionState) {
        _legacyInteractionState.update(transform)
    }

    private fun setError(reason: String) {
        _legacyComposerState.update { it.copy(error = reason) }
        _state.update { it.copy(error = reason) }
    }

    private fun emitEffect(effect: ChatEffect) {
        _effects.tryEmit(effect)
    }

    fun replaceDraft(value: String, requestFocus: Boolean = false, resetInput: Boolean = false) {
        _legacyComposerState.update {
            it.copy(
                input = value,
                attachments = it.attachments.syncReferences(value),
                focusInputAfterQuote = if (requestFocus) true else it.focusInputAfterQuote,
                inputResetKey = if (resetInput) it.inputResetKey + 1 else it.inputResetKey,
            )
        }
        syncErrorFromLegacy()
    }

    private fun syncErrorFromLegacy() {
        val error = _legacyComposerState.value.error
        _state.update { if (it.error == error) it else it.copy(error = error) }
    }

    private fun extractAtQuery(input: String): Pair<Int, String>? {
        if (input.lastOrNull()?.isWhitespace() == true) return null
        val atIndex = maxOf(input.lastIndexOf('@'), input.lastIndexOf('＠'))
        if (atIndex < 0) return null
        val before = input.getOrNull(atIndex - 1)
        if (before != null && !before.isWhitespace() && before !in "([{<\"'，。！？、；：") return null
        val query = input.substring(atIndex + 1).trim()
        if (query.isEmpty() || query.any { it.isWhitespace() }) return null
        return atIndex to query
    }

    private fun ChatRoomMessage.toBarrageUiModel(now: Long): ChatBarrageUiModel =
        ChatBarrageUiModel(
            id = oId.ifBlank { "barrager:$now:${content.hashCode()}" },
            author = displayName,
            avatarUrl = userAvatarURL,
            content = content,
            color = barragerColor.ifBlank { DefaultBarragerColor },
            createdAtMs = now,
        )

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun Result<*>.appearanceError(): String? = exceptionOrNull()?.appearanceMessage()

    private fun ChatAppearanceUiState.withPhase(phase: ChatAppearancePhase, error: String?): ChatAppearanceUiState = copy(
        phase = phase,
        error = error,
        isLoading = phase == ChatAppearancePhase.Loading,
        isSaving = phase == ChatAppearancePhase.Submitting || phase == ChatAppearancePhase.Verifying,
    )

    private companion object {
        const val MaxBarragerLength = 4096
        const val DefaultBarragerColor = "#ffffff"
        const val RealtimeLeaveGraceMs = 350L
    }
}

internal data class ChatLegacyComposerState(
    val input: String = "",
    val cursorPosition: Int = 0,
    val cursorRequest: Int? = null,
    val quote: ChatQuote? = null,
    val focusInputAfterQuote: Boolean = false,
    val inputResetKey: Int = 0,
    val isSending: Boolean = false,
    val attachments: ComposerAttachments = ComposerAttachments(),
    val attachmentPanelOpen: Boolean = false,
    val emojiPanelOpen: Boolean = false,
    val emojiGroups: List<EmojiGroupView> = emptyList(),
    val emojiItems: List<EmojiItemView> = emptyList(),
    val selectedEmojiGroupId: String = "",
    val isLoadingEmojiPack: Boolean = false,
    val emojiPackError: String? = null,
    val favoriteEmojiUrl: String? = null,
    val isFavoritingEmoji: Boolean = false,
    val atAnchor: Int? = null,
    val atQuery: String? = null,
    val atCandidates: List<AtUserCandidate> = emptyList(),
    val atLoading: Boolean = false,
    val atError: String? = null,
    val error: String? = null,
)

internal data class ChatLegacyInteractionState(
    val packetTypes: Map<String, String> = emptyMap(),
    val packetCatalogStatus: String = "",
    val packetCatalogLoading: Boolean = false,
    val packetRiskPrompt: ChatRoomMessage? = null,
    val redPacketComposerOpen: Boolean = false,
    val redPacketType: String = "random",
    val redPacketMoney: String = "32",
    val redPacketCounts: Map<String, String> = emptyMap(),
    val redPacketMessage: String = DefaultRedPacketMessage,
    val redPacketReceivers: String = "",
    val redPacketGesture: Int = 0,
    val redPacketBalance: Long? = null,
    val redPacketMembershipActive: Boolean? = null,
    val redPacketMembershipKnown: Boolean = false,
    val isSendingRedPacket: Boolean = false,
    val redPacketMoneyError: String? = null,
    val redPacketCountError: String? = null,
    val redPacketReceiversError: String? = null,
    val redPacketResult: RedPacketOpenResult? = null,
    val redPacketResultSource: ChatRoomMessage? = null,
    val attachmentPanelOpen: Boolean = false,
) {
    fun withPacketType(value: String) = if (value == redPacketType) this else copy(
        redPacketType = value,
        redPacketMoney = if (value == RedPacketTypeRockPaperScissors && (redPacketMoney.toIntOrNull() ?: 0) < 256) "256" else redPacketMoney,
        redPacketMessage = if (redPacketMessage == defaultRedPacketMessage(redPacketType)) defaultRedPacketMessage(value) else redPacketMessage,
        redPacketMoneyError = null,
        redPacketCountError = null,
        redPacketReceiversError = null,
    )

    val redPacketCount: String
        get() = redPacketCounts[redPacketType] ?: if (redPacketType == RedPacketTypeRockPaperScissors) "1" else "5"

    fun toRedPacketFormState(): RedPacketFormState =
        RedPacketFormState(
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
        )
}

private data class RealtimeConnectConfig(
    val shouldBlockMessage: (ChatRoomMessage) -> Boolean,
    val isRoomVisible: () -> Boolean,
    val shouldFollowBottom: () -> Boolean,
)
