package dev.fishpi.mobile.realtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.fishpi.mobile.MainActivity
import dev.fishpi.mobile.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object RealtimeNotifier {
    const val CHANNEL_KEEPALIVE = "fishpi.keepalive"
    const val CHANNEL_CHAT = "fishpi.chat"
    const val CHANNEL_CHAT_MENTIONS = "fishpi.chat.mentions"
    const val CHANNEL_PRIVATE = "fishpi.private"
    const val CHANNEL_SYSTEM = "fishpi.system"
    const val KEEPALIVE_NOTIFICATION_ID = 1001
    const val KEEPALIVE_RESTORE_NOTIFICATION_ID = 7101

    private const val LEGACY_CHANNEL_MESSAGES = "fishpi.messages"
    internal const val ROOM_SUMMARY_ID = 1900
    private const val ROOM_OWNER = "fishpi.room.owner"
    private const val ROOM_ALERT_AT = "fishpi.room.alertAt"
    private const val ROOM_ALERT_INTERVAL = 30_000L
    private const val ROOM_UPDATE_INTERVAL = 1_000L
    private val roomScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pendingRoom: RoomBatch? = null
    private var roomJob: Job? = null
    private var lastRoomPost = -ROOM_UPDATE_INTERVAL
    private var lastRoomAlert = -ROOM_ALERT_INTERVAL

    private data class RoomBatch(
        val source: RealtimeSource,
        val body: String,
        val target: RealtimeNavTarget.ChatRoom,
        val count: Int,
        val allowed: () -> Boolean,
    )

    enum class MessageCategory(
        val channelId: String,
        val channelName: String,
        val importance: Int,
        val description: String,
    ) {
        Chat(
            channelId = CHANNEL_CHAT,
            channelName = "聊天室消息",
            importance = NotificationManager.IMPORTANCE_HIGH,
            description = "聊天室普通消息",
        ),
        ChatMention(
            channelId = CHANNEL_CHAT_MENTIONS,
            channelName = "聊天室提及与关键词",
            importance = NotificationManager.IMPORTANCE_HIGH,
            description = "有人提到你、引用你或命中关键词",
        ),
        Private(
            channelId = CHANNEL_PRIVATE,
            channelName = "私聊消息",
            importance = NotificationManager.IMPORTANCE_HIGH,
            description = "收到私聊消息",
        ),
        System(
            channelId = CHANNEL_SYSTEM,
            channelName = "系统通知",
            importance = NotificationManager.IMPORTANCE_DEFAULT,
            description = "回复、关注、积分等系统通知",
        ),
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.deleteNotificationChannel(LEGACY_CHANNEL_MESSAGES)

        val keepAlive = NotificationChannel(
            CHANNEL_KEEPALIVE,
            "后台保活",
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = "维持聊天室长连接的常驻通知"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        manager.createNotificationChannel(keepAlive)

        MessageCategory.values().forEach { category ->
            val channel = NotificationChannel(
                category.channelId,
                category.channelName,
                category.importance,
            ).apply {
                description = category.description
            }
            manager.createNotificationChannel(channel)
        }
    }

    @Synchronized
    internal fun updateRoomSummary(
        context: Context,
        source: RealtimeSource,
        body: String,
        target: RealtimeNavTarget.ChatRoom,
        allowed: () -> Boolean,
    ) {
        if (!accepts(source)) return
        val previous = pendingRoom?.takeIf { it.source.session == source.session }
        pendingRoom = RoomBatch(source, body, target, (previous?.count ?: 0) + 1, allowed)
        if (roomJob != null) return
        val wait = lastRoomPost + ROOM_UPDATE_INTERVAL - SystemClock.elapsedRealtime()
        if (wait <= 0) {
            postRoomSummary(context)
        } else {
            roomJob = roomScope.launch {
                delay(wait)
                synchronized(this@RealtimeNotifier) {
                    if (roomJob === coroutineContext[Job]) {
                        roomJob = null
                        runCatching { postRoomSummary(context) }
                    }
                }
            }
        }
    }

    private fun postRoomSummary(context: Context) {
        val batch = pendingRoom ?: return
        pendingRoom = null
        val source = currentSourceFor(batch.source.session) ?: return
        if (!batch.allowed()) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val owner = source.session.username
        val active = manager.activeNotifications.firstOrNull { it.id == ROOM_SUMMARY_ID && it.tag == null }
            ?.notification?.takeIf { it.extras.getString(ROOM_OWNER) == owner }
        val count = (active?.number ?: 0) + batch.count
        val now = SystemClock.elapsedRealtime()
        val previous = maxOf(lastRoomAlert, active?.extras?.getLong(ROOM_ALERT_AT, -ROOM_ALERT_INTERVAL) ?: -ROOM_ALERT_INTERVAL)
        val silent = now - previous in 0 until ROOM_ALERT_INTERVAL
        val alertAt = if (silent) previous else now
        val posted = notify(
            context, ROOM_SUMMARY_ID, "聊天室 · $count 条新消息", batch.body, batch.target, MessageCategory.Chat, source,
            roomCount = count, silent = silent, alertAt = alertAt,
        )
        if (posted) {
            lastRoomPost = now
            lastRoomAlert = alertAt
        }
    }

    private fun currentSourceFor(session: RealtimeSession) = RealtimeConnectionManager.currentSource()
        ?.takeIf { it.session == session && accepts(it) }

    @Synchronized
    internal fun clearRoomSummary(context: Context) {
        roomJob?.cancel()
        roomJob = null
        pendingRoom = null
        lastRoomPost = -ROOM_UPDATE_INTERVAL
        lastRoomAlert = -ROOM_ALERT_INTERVAL
        runCatching { NotificationManagerCompat.from(context).cancel(ROOM_SUMMARY_ID) }
    }

    @Synchronized
    fun clearAccountDeliveries(context: Context) {
        RealtimeConnectionManager.currentSource()?.revoked = true
        clearRoomSummary(context)
        NavigationReceipts.clear(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.activeNotifications.filter { it.id != KEEPALIVE_NOTIFICATION_ID }.forEach { manager.cancel(it.tag, it.id) }
    }

    internal fun accepts(source: RealtimeSource): Boolean =
        RealtimeConnectionManager.currentSource() === source && !source.revoked

    fun cancelKeepAliveRestoreNotice(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(KEEPALIVE_RESTORE_NOTIFICATION_ID)
        }
    }

    fun resetChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.deleteNotificationChannel(CHANNEL_KEEPALIVE)
        MessageCategory.values().forEach { manager.deleteNotificationChannel(it.channelId) }
        manager.deleteNotificationChannel(LEGACY_CHANNEL_MESSAGES)
        ensureChannels(context)
    }

    fun buildKeepAliveNotification(context: Context): Notification {
        ensureChannels(context)
        return NotificationCompat.Builder(context, CHANNEL_KEEPALIVE)
            .setContentTitle("摸鱼派")
            .setContentText("服务运行中")
            .setSmallIcon(R.drawable.ic_client_chat)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentIntent(context, RealtimeNavTarget.Notice, 0))
            .build()
    }

    fun notify(
        context: Context,
        id: Int,
        title: String,
        body: String,
        target: RealtimeNavTarget,
        category: MessageCategory,
        whenMillis: Long = System.currentTimeMillis(),
    ): Boolean = notify(context, id, title, body, target, category, RealtimeConnectionManager.currentSource(), whenMillis)

    @Synchronized
    internal fun notify(
        context: Context,
        id: Int,
        title: String,
        body: String,
        target: RealtimeNavTarget,
        category: MessageCategory,
        source: RealtimeSource?,
        whenMillis: Long = System.currentTimeMillis(),
        roomCount: Int = 0,
        silent: Boolean = false,
        alertAt: Long = 0L,
    ): Boolean {
        if (source != null && !accepts(source)) return false
        if (source?.session?.username.isNullOrBlank() && target != RealtimeNavTarget.Notice) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val channel = manager.getNotificationChannel(category.channelId) ?: run {
            ensureChannels(context)
            manager.getNotificationChannel(category.channelId) ?: return false
        }
        if (channel.importance == NotificationManager.IMPORTANCE_NONE) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return false
        }
        val notification = NotificationCompat.Builder(context, category.channelId)
            .setWhen(whenMillis.takeIf { it > 0 } ?: System.currentTimeMillis())
            .setShowWhen(true)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSmallIcon(R.drawable.ic_client_chat)
            .setLargeIcon(appLogoBitmap(context))
            .setAutoCancel(true)
            .setCategory(
                if (category == MessageCategory.System) {
                    NotificationCompat.CATEGORY_STATUS
                } else {
                    NotificationCompat.CATEGORY_MESSAGE
                },
            )
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .apply {
                if (roomCount > 0) {
                    setNumber(roomCount)
                    addExtras(Bundle().apply {
                        putString(ROOM_OWNER, source?.session?.username)
                        putLong(ROOM_ALERT_AT, alertAt)
                    })
                    if (silent) setSilent(true).setOnlyAlertOnce(true)
                }
            }
            .setContentIntent(contentIntent(context, target, id, source?.session?.username.orEmpty()))
            .build()
        return runCatching {
            val tag = NavigationReceipts.tag(source?.session?.username.orEmpty(), target)
            NotificationManagerCompat.from(context).notify(tag, id, notification)
            true
        }.getOrElse {
            false
        }
    }

    private fun appLogoBitmap(context: Context): android.graphics.Bitmap? = runCatching {
        val drawable = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_fishpi_logo)
            ?: return null
        val size = 128
        val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        bitmap
    }.getOrNull()

    private fun contentIntent(
        context: Context,
        target: RealtimeNavTarget,
        requestCode: Int,
        owner: String = RealtimeConnectionManager.currentSource()?.session?.username.orEmpty(),
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            NavigationReceipts.attach(context, this, requestCode, owner, target)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
