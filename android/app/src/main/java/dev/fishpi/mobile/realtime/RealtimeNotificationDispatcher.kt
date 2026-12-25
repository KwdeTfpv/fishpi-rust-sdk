package dev.fishpi.mobile.realtime

import android.content.Context
import android.os.SystemClock
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.data.ChatContentKind
import dev.fishpi.mobile.data.ChatMediaKind
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.data.NotificationPrefs
import dev.fishpi.mobile.data.RoomMessagesNative
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.data.StreamConversation
import dev.fishpi.mobile.data.StreamNotice
import dev.fishpi.mobile.data.read
import dev.fishpi.mobile.data.roomBody
import dev.fishpi.mobile.data.toChatRoomMessage
import dev.fishpi.mobile.domain.notice.noticeRoomLink
import dev.fishpi.mobile.shared.message.blocksChatMessage
import dev.fishpi.mobile.shared.message.toPlainSummary
import dev.fishpi.mobile.utils.FishPiMentionRegex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

private const val ROOM_DEDUP_MS = 30_000L

class RealtimeNotificationDispatcher(
    private val appContext: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val store = SessionStore(appContext)
    private val quoteUser = Regex("""引用 @([A-Za-z0-9_-]+)""")
    private val memberLink = Regex("""/member/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)

    @Volatile
    var chatRoomVisible: Boolean = false
        set(value) {
            field = value
            if (value) RealtimeNotifier.clearRoomSummary(appContext)
        }

    @Volatile
    var appInForeground: Boolean = false

    internal data class ForegroundAccount(val handle: Long, val privatePeer: String?)
    internal var foregroundAccount: ForegroundAccount? = null

    private var nextId = 2000
    private val recentKeys = mutableMapOf<String, Long>()

    fun start() {
        RealtimeConnectionManager.signals.onEach { delivery ->
            val source = RealtimeConnectionManager.currentSource() ?: return@onEach
            if (!RealtimeNotifier.accepts(source) || delivery.source.session != source.session) return@onEach
            try {
                when (val value = delivery.value) {
                    is RealtimeSignal.Chat -> if (source === delivery.source) onChatMessage(source, value.message)
                    is RealtimeSignal.Private -> onPrivateNotice(source, value.row)
                    is RealtimeSignal.Notice -> onNoticeEvent(source, value.row)
                }
            } catch (failure: CancellationException) { throw failure }
            catch (_: RuntimeException) { return@onEach }
        }.launchIn(scope)
    }

    private val NotificationPrefs.roomAlertsEnabled: Boolean
        get() = chatMessages || chatMentions || chatKeywordAlerts

    private fun onChatMessage(source: RealtimeSource, message: ChatRoomMessage) {
        if (message.contentKind == ChatContentKind.System ||
            message.contentKind == ChatContentKind.Barrage ||
            message.userName.isBlank()
        ) {
            return
        }
        val self = source.session.username
        val prefs = store.getNotificationPrefs()
        if (self.isBlank() || !prefs.roomAlertsEnabled) return
        val sender = message.displayName
        val key = message.oId.ifBlank { "$sender:${message.content.hashCode()}:${message.time}" }
        if (!reserveDelivery(source, "chat:$key")) return
        if (message.userName.equals(self, ignoreCase = true) || message.unavailable || store.getChatFilters().blocksChatMessage(message)) return

        val raw = message.content
        val rawWithoutQuote = raw.substringBefore("##### 引用")
        val plain = rawWithoutQuote.toNotificationText()
        val quotedSelf = prefs.chatMentions && quoteUser.findAll(raw).any { it.groupValues[1].equals(self, true) }
        val mentioned = prefs.chatMentions && (
            FishPiMentionRegex.findAll(plain).any { it.groupValues[1].equals(self, true) } ||
                memberLink.findAll(rawWithoutQuote).any { it.groupValues[1].equals(self, true) }
            )
        val hitKeyword = if (prefs.chatKeywordAlerts && !quotedSelf && !mentioned) {
            prefs.matchedChatKeyword(plain) ?: prefs.matchedChatKeyword(rawWithoutQuote)
        } else null
        val priority = quotedSelf || mentioned || hitKeyword != null
        if (!priority && (!prefs.chatMessages || chatRoomVisible)) return

        val preview = when (message.contentKind) {
            ChatContentKind.RedPacket -> "[红包]"
            ChatContentKind.Music -> "[音乐] ${message.music?.title.orEmpty()}".trim()
            ChatContentKind.Weather -> "[天气]"
            else -> plain.ifBlank {
                when {
                    message.media.any { it.kind == ChatMediaKind.Image } -> "[图片]"
                    message.media.any { it.kind == ChatMediaKind.Video } -> "[视频]"
                    else -> "[消息]"
                }
            }
        }.take(120)
        val target = RealtimeNavTarget.ChatRoom(message.oId.ifBlank { null })
        if (!priority) {
            RealtimeNotifier.updateRoomSummary(appContext, source, "$sender：$preview", target) {
                !chatRoomVisible && store.getNotificationPrefs().chatMessages && !store.getChatFilters().blocksChatMessage(message)
            }
            return
        }
        val title = when {
            quotedSelf -> "$sender 引用了你的消息"
            mentioned -> "$sender @你"
            !hitKeyword.isNullOrBlank() -> "$sender 提到了 ${hitKeyword.trim().take(40)}"
            else -> sender
        }
        deliverMessage(source, title, preview, message.userAvatarURL, target)
    }

    private fun deliverMessage(
        source: RealtimeSource, title: String, preview: String, avatar: String,
        target: RealtimeNavTarget, peerName: String? = null,
    ) {
        val session = source.session
        scope.launch(Dispatchers.Main.immediate) {
            if (!RealtimeNotifier.accepts(source)) return@launch
            val account = foregroundAccount
            val privateChat = target as? RealtimeNavTarget.PrivateChat
            if (account != null && account.handle != session.handle) return@launch
            if (appInForeground && account != null && (privateChat != null || chatRoomVisible)) {
                val peer = account.privatePeer
                if (privateChat != null && peer != null && (peer == privateChat.peer || peer.equals(peerName, true))) return@launch
                FishPiNotifier.show(
                    title = if (privateChat != null && title != "私信") "$title · 私信" else title,
                    message = preview,
                    avatarUrl = avatar,
                    durationMs = 5_000L,
                    onLocate = {
                        val current = RealtimeConnectionManager.currentSource()
                        if (current != null && current.session == session && RealtimeNotifier.accepts(current)) {
                            PendingRealtimeNavigation.open(appContext, session.username, target)
                        } else {
                            FishPiNotifier.show("账号会话已变更，请在通知中心查看")
                        }
                    },
                )
            } else {
                if (privateChat != null && appInForeground) return@launch
                scope.launch {
                    RealtimeNotifier.notify(
                        context = appContext, source = source, id = if (privateChat == null) notificationId() else 3000,
                        title = title, body = preview, target = target,
                        category = if (privateChat == null) RealtimeNotifier.MessageCategory.ChatMention else RealtimeNotifier.MessageCategory.Private,
                    )
                }
            }
        }
    }

    private fun onPrivateNotice(source: RealtimeSource, row: StreamConversation) {
        if (!store.getNotificationPrefs().privateMessages || row.peerId.isBlank()) return
        if (!reserveDelivery(source, "private:${row.peerId}:${row.lastId}")) return
        deliverMessage(
            source, row.nickname.ifBlank { row.userName }.ifBlank { "私信" },
            row.preview.toNotificationText().take(120).ifBlank { "[新消息]" }, row.avatar,
            RealtimeNavTarget.PrivateChat("id:${row.peerId}"), row.userName,
        )
    }

    private fun onNoticeEvent(source: RealtimeSource, row: StreamNotice) {
        val prefs = store.getNotificationPrefs()
        val room = noticeRoomLink(row.url)
        if (room != null) {
            val roomId = room.messageId ?: return
            if (!prefs.roomAlertsEnabled || !row.available || row.actor.equals(source.session.username, true)) return
            if (!reserveDelivery(source, "notice:${row.id}")) return
            recoverRoomAlert(source, roomId)
            return
        }
        if (appInForeground || !prefs.notices || !reserveDelivery(source, "notice:${row.id}")) return
        RealtimeNotifier.notify(
            context = appContext,
            source = source,
            id = 4001,
            title = row.title.toNotificationText().take(100).ifBlank { "摸鱼派通知" },
            body = row.description.toNotificationText().take(120).ifBlank { "新未读通知" },
            target = RealtimeNavTarget.Notice,
            category = RealtimeNotifier.MessageCategory.System,
            whenMillis = row.createdAt,
        )
    }

    private fun recoverRoomAlert(source: RealtimeSource, roomId: String) {
        scope.launch {
            delay(1_500L)
            val current = RealtimeConnectionManager.currentSource() ?: return@launch
            if (current.session != source.session || !RealtimeNotifier.accepts(current)) return@launch
            val handle = current.session.handle
            try {
                if (recentRoomMessage(handle, roomId) || !store.getNotificationPrefs().roomAlertsEnabled) return@launch
                val message = RealtimeConnectionManager.roomState(handle).first().messages.firstOrNull { it.oId == roomId }
                    ?: RoomMessagesNative::message.read(handle, roomBody("id" to roomId)).toChatRoomMessage()
                if (message.oId == roomId && RealtimeNotifier.accepts(current)) onChatMessage(current, message)
            } catch (failure: CancellationException) { throw failure }
            catch (_: Exception) { return@launch }
        }
    }

    @Synchronized
    private fun recentRoomMessage(handle: Long, roomId: String): Boolean {
        val last = recentKeys["$handle:chat:$roomId"] ?: return false
        return SystemClock.elapsedRealtime() - last < ROOM_DEDUP_MS
    }

    @Synchronized
    private fun reserveDelivery(source: RealtimeSource, localKey: String): Boolean {
        if (!RealtimeNotifier.accepts(source)) return false
        val key = "${source.session.handle}:$localKey"
        val now = SystemClock.elapsedRealtime()
        recentKeys.entries.removeAll { now - it.value > ROOM_DEDUP_MS }
        val window = if (localKey.startsWith("chat:")) ROOM_DEDUP_MS else 10_000L
        if (recentKeys[key]?.let { now - it < window } == true) return false
        if (recentKeys.size >= 512) recentKeys.remove(recentKeys.keys.first())
        recentKeys[key] = now
        return true
    }

    @Synchronized
    private fun notificationId(): Int {
        nextId += 1
        if (nextId > 2999) nextId = 2000
        return nextId
    }

    private fun String.toNotificationText(): String = toPlainSummary()
}
