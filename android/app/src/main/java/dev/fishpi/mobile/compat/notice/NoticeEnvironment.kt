package dev.fishpi.mobile.compat.notice

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.fishpi.mobile.data.NotificationPrefs
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.realtime.RealtimeLifecycleController
import dev.fishpi.mobile.realtime.RealtimeNavTarget
import dev.fishpi.mobile.realtime.RealtimeNotifier

internal data class DeliveryPreferences(
    val keepAlive: Boolean,
    val chatMessages: Boolean,
    val chatMentions: Boolean,
    val chatKeywordAlerts: Boolean,
    val chatKeywords: List<String>,
    val privateMessages: Boolean,
    val notices: Boolean,
)
internal data class ChannelSetting(val label: String, val id: String, val enabled: Boolean)
internal data class NoticeEnvironmentState(val permitted: Boolean, val enabled: Boolean, val exempt: Boolean, val channels: List<ChannelSetting>)

internal class NoticeEnvironment(context: Context) {
    private val app = context.applicationContext
    private val store = SessionStore(app)
    private val packageUri get() = Uri.fromParts("package", app.packageName, null)
    val keepAlive = RealtimeLifecycleController.status
    fun prefs() = store.getNotificationPrefs().run {
        DeliveryPreferences(keepAlive, chatMessages, chatMentions, chatKeywordAlerts, chatKeywords, privateMessages, notices)
    }
    fun save(prefs: DeliveryPreferences) {
        val previous = store.getNotificationPrefs()
        store.saveNotificationPrefs(prefs.run {
            NotificationPrefs(keepAlive, chatMessages, chatMentions, chatKeywordAlerts, chatKeywords, privateMessages, notices)
        })
        if (previous.chatMessages && !prefs.chatMessages) RealtimeNotifier.clearRoomSummary(app)
        if (previous.keepAlive != prefs.keepAlive) RealtimeLifecycleController.onKeepAlivePrefChanged()
    }
    fun snapshot(): NoticeEnvironmentState {
        RealtimeNotifier.ensureChannels(app)
        val manager = app.getSystemService(NotificationManager::class.java)
        val channels = RealtimeNotifier.MessageCategory.entries.map { it.channelName to it.channelId } + ("后台保活" to RealtimeNotifier.CHANNEL_KEEPALIVE)
        return NoticeEnvironmentState(
            Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            NotificationManagerCompat.from(app).areNotificationsEnabled(),
            app.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(app.packageName) == true,
            channels.map { (name, id) -> ChannelSetting(name, id, (manager?.getNotificationChannel(id)?.importance ?: NotificationManager.IMPORTANCE_NONE) > NotificationManager.IMPORTANCE_NONE) },
        )
    }
    fun notificationSettings(channel: String? = null): Boolean {
        val main = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName)
        val specific = channel?.let { Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, it) }
        return listOfNotNull(specific, main, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)).any(::open)
    }
    fun battery(exempt: Boolean): Boolean = (!exempt && open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri))) || open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    fun repair() {
        RealtimeNotifier.resetChannels(app)
        RealtimeLifecycleController.onNotificationChannelsReset()
    }
    fun test() = RealtimeNotifier.notify(app, 7001, "摸鱼派", "这是一条社区测试通知", RealtimeNavTarget.Notice, RealtimeNotifier.MessageCategory.System)
    private fun open(intent: Intent): Boolean = runCatching { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
}
