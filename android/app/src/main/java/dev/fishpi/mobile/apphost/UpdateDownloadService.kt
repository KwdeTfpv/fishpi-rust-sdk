package dev.fishpi.mobile.apphost

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.snapshotFlow
import dev.fishpi.mobile.FishPiApplication
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class UpdateDownloadService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val updates get() = (application as FishPiApplication).updates
    private var observer: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        val target = Intent(this, MainActivity::class.java).setAction(OPEN)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(this, ID, target, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val builder = Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
            .setOnlyAlertOnce(true).setContentIntent(pending).setOngoing(true)
            .setContentTitle("正在下载安装包").setProgress(100, 0, true)
        try {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "版本下载", NotificationManager.IMPORTANCE_LOW))
            startForeground(ID, builder.build())
        } catch (_: RuntimeException) {
            FishPiNotifier.show("系统限制了后台下载，请保持应用在前台")
            stopSelf(startId)
            return START_NOT_STICKY
        }
        observer?.cancel()
        observer = scope.launch {
            snapshotFlow { updates.state }.map { state ->
                if (state == null || state.phase != UpdatePhase.Downloading) null
                else state.info.tagName to (state.bytes * 100 / state.info.sizeBytes).toInt().coerceIn(0, 100)
            }.distinctUntilChanged().collect { progress ->
                if (progress == null) {
                    stopSelf(startId)
                } else {
                    val (tag, percent) = progress
                    builder.setContentText("$tag · $percent% · 点击查看").setProgress(100, percent, false)
                    runCatching { manager.notify(ID, builder.build()) }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        updates.control(UpdateAction.Pause)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val OPEN = "dev.fishpi.mobile.OPEN_UPDATE"
        private const val CHANNEL = "fishpi.update"
        private const val ID = 62017

        fun start(context: Context) {
            try { context.startForegroundService(Intent(context, UpdateDownloadService::class.java)) }
            catch (_: RuntimeException) { FishPiNotifier.show("系统限制了后台下载，请保持应用在前台") }
        }
    }
}
