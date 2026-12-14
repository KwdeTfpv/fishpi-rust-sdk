package dev.fishpi.mobile.realtime

import android.content.Context
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.data.ChatContentKind
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.data.StreamConversation
import dev.fishpi.mobile.data.StreamNotice
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.shared.message.toPlainSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

// 订阅实时事件，按用户偏好决定是否弹系统通知；不触碰 UI
class RealtimeNotificationDispatcher(
    private val appContext: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val store = SessionStore(appContext)

    @Volatile
    var chatRoomVisible: Boolean = false

    @Volatile
    var appInForeground: Boolean = false

    private var nextId = 2000
    private val recentKeys = mutableMapOf<String, Long>()

    fun start() {
        RealtimeConnectionManager.signals.onEach { delivery ->
            val source = delivery.source
            if (!RealtimeNotifier.accepts(source)) return@onEach
            when (val value = delivery.value) {
                is RealtimeSignal.Chat -> onChatMessage(source, value.message)
                is RealtimeSignal.Private -> onPrivateNotice(source, value.row)
                is RealtimeSignal.Notice -> onNoticeEvent(source, value.row)
            }
        }.launchIn(scope)
    }

    private fun onChatMessage(source: RealtimeSource, message: ChatRoomMessage) {
        if (message.contentKind == ChatContentKind.System ||
            message.contentKind == ChatContentKind.Barrage ||
            message.userName.isBlank()
        ) {
            return
        }
        val prefs = store.getNotificationPrefs()
        val self = source.session.username
        if (message.userName.equals(self, ignoreCase = true)) {
            return
        }

        val raw = message.content
        val rawWithoutQuote = raw.substringBefore("##### 引用").ifBlank { raw }
        val quotedSelf = self.isNotBlank() && raw.contains("引用 @$self")
        val plain = rawWithoutQuote.toNotificationText()
        val mentioned = self.isNotBlank() && (
            raw.contains("/member/$self", ignoreCase = true) ||
                plain.contains("@$self", ignoreCase = true)
            )
        val hitKeyword = if (prefs.chatKeywordsOnly) {
            prefs.matchedChatKeyword(plain) ?: prefs.matchedChatKeyword(rawWithoutQuote)
        } else {
            null
        }

        val shouldNotify = when {
            quotedSelf || mentioned -> prefs.chatMentions
            prefs.chatKeywordsOnly -> hitKeyword != null
            else -> false
        }
        if (!shouldNotify) {
            return
        }

        val sender = message.userNickname.ifBlank { message.userName }
        val key = "chat:${message.oId.ifBlank { message.content.hashCode().toString() }}:${message.time}"
        if (!shouldEmit(source, key)) return
        if (chatRoomVisible && appInForeground) {
            val label = when {
                quotedSelf || mentioned -> "你"
                else -> hitKeyword ?: "关键词"
            }
            scope.launch(Dispatchers.Main.immediate) {
                if (RealtimeNotifier.accepts(source) && chatRoomVisible && appInForeground) FishPiNotifier.show(
                    message = "${sender}提到了 $label",
                    avatarUrl = message.userAvatarURL,
                    durationMs = 3_000L,
                )
            }
            return
        }
        RealtimeNotifier.notify(
            context = appContext,
            source = source,
            id = notificationId(),
            title = when {
                quotedSelf -> "$sender 引用你的消息"
                mentioned -> "$sender @你"
                else -> sender
            },
            body = plain.take(120).ifBlank { "[消息]" },
            target = RealtimeNavTarget.ChatRoom(message.oId.ifBlank { null }),
            category = RealtimeNotifier.MessageCategory.ChatMention,
        )
    }

    private fun onPrivateNotice(source: RealtimeSource, row: StreamConversation) {
        if (appInForeground || !store.getNotificationPrefs().privateMessages) return
        if (!shouldEmit(source, "private:${row.peerId}:${row.lastId}")) return
        RealtimeNotifier.notify(
            context = appContext,
            source = source,
            id = privateNotificationId(row.peerId),
            title = row.nickname.ifBlank { row.userName }.ifBlank { "私信" },
            body = row.preview.toNotificationText().take(120).ifBlank { "[新消息]" },
            target = RealtimeNavTarget.PrivateChat("id:${row.peerId}"),
            category = RealtimeNotifier.MessageCategory.Private,
        )
    }

    private fun onNoticeEvent(source: RealtimeSource, row: StreamNotice) {
        if (appInForeground) {
            return
        }
        val prefs = store.getNotificationPrefs()
        if (!prefs.notices) {
            return
        }
        if (!shouldEmit(source, "notice:${row.id}")) return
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

    @Synchronized
    private fun shouldEmit(source: RealtimeSource, localKey: String): Boolean {
        if (!RealtimeNotifier.accepts(source)) return false
        val key = "${source.session.handle}:$localKey"
        val now = System.currentTimeMillis()
        recentKeys.entries.removeAll { now - it.value > 30_000L }
        val last = recentKeys[key]
        if (last != null && now - last < 10_000L) return false
        if (recentKeys.size >= 512) recentKeys.remove(recentKeys.keys.first())
        recentKeys[key] = now
        return true
    }

    private fun notificationId(): Int {
        nextId += 1
        if (nextId > 2999) nextId = 2000
        return nextId
    }

    private fun privateNotificationId(peer: String): Int =
        3000 + (peer.hashCode() and 0x3E7)

    private fun String.toNotificationText(): String = toPlainSummary()
}
