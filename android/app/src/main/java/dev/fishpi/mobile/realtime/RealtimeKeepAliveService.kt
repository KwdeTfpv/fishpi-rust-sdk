package dev.fishpi.mobile.realtime

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.data.account.AccountRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class RealtimeKeepAliveService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var startup: Job? = null
    private var lastStartId = 0
    private var stopReason = KeepAliveStopReason.User

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopReason = KeepAliveStopReason.User
        val started = runCatching {
            val notification = RealtimeNotifier.buildKeepAliveNotification(this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    RealtimeNotifier.KEEPALIVE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(RealtimeNotifier.KEEPALIVE_NOTIFICATION_ID, notification)
            }
        }.isSuccess
        if (!started) {
            stopReason = KeepAliveStopReason.Error
            RealtimeLifecycleController.onServiceStopped(stopReason)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        lastStartId = startId
        if (!SessionStore(this).getNotificationPrefs().keepAlive) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (startup?.isActive != true) startup = scope.launch {
            val repository = AccountRepository.get(this@RealtimeKeepAliveService)
            try {
                repository.startup()
                if (repository.accounts.value.current == null) {
                    stopReason = KeepAliveStopReason.NoSession
                    stopSelf(lastStartId)
                } else RealtimeLifecycleController.onServiceStarted()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                stopReason = KeepAliveStopReason.Error
                stopSelf(lastStartId)
            }
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int) {
        stopReason = KeepAliveStopReason.Timeout
        RealtimeLifecycleController.onServiceStopped(stopReason)
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopReason = KeepAliveStopReason.Timeout
        RealtimeLifecycleController.onServiceStopped(stopReason)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
        RealtimeLifecycleController.onServiceStopped(stopReason)
        if (stopReason == KeepAliveStopReason.Error || stopReason == KeepAliveStopReason.Timeout) {
            RealtimeLifecycleController.requestForegroundRestore()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    companion object {
        fun start(context: Context): Boolean {
            val intent = Intent(context, RealtimeKeepAliveService::class.java)
            return runCatching {
                val component = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                component != null
            }.getOrDefault(false)
        }

        fun refresh(context: Context): Boolean = start(context)

        fun stop(context: Context) {
            context.stopService(Intent(context, RealtimeKeepAliveService::class.java))
        }
    }
}
