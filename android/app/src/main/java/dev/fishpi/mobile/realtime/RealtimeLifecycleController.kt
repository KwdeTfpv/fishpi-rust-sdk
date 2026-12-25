package dev.fishpi.mobile.realtime

import android.content.Context
import dev.fishpi.mobile.data.account.AccountRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import dev.fishpi.mobile.data.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class KeepAliveStatus {
    Stopped,
    Starting,
    Running,
    StoppedBySystem,
    NoSession,
    Error,
}

enum class KeepAliveStopReason {
    User,
    Timeout,
    NoSession,
    Error,
    System,
}

object RealtimeLifecycleController {
    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var foreground = false

    @Volatile
    private var session: RealtimeSession? = null

    @Volatile
    private var serviceRunning = false

    @Volatile
    private var serviceStarting = false

    @Volatile
    private var lastNetworkRestartAt = 0L

    private val _status = MutableStateFlow(KeepAliveStatus.Stopped)
    val status: StateFlow<KeepAliveStatus> = _status.asStateFlow()

    private val lifecycle = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun attach(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val repository = AccountRepository.get(context)
        lifecycle.launch {
            repository.accounts.map { it.current?.let { account -> RealtimeSession(account.handle, account.user.userName) } }
                .distinctUntilChanged().collect { next ->
                    if (session == next) return@collect
                    session = next
                    if (next == null) stopEverything()
                    else if (foreground || (serviceRunning && keepAliveEnabled())) {
                        runCatching { RealtimeConnectionManager.start(next) }
                            .onFailure { _status.value = KeepAliveStatus.Error }
                        reconcileService()
                    } else RealtimeConnectionManager.stop()
                }
        }
        RealtimeNetworkMonitor.register(context.applicationContext)
    }

    fun onForeground(isForeground: Boolean) {
        foreground = isForeground
        val current = session
        if (isForeground) {
            appContext?.let { RealtimeNotifier.cancelKeepAliveRestoreNotice(it) }
            if (current != null && !RealtimeConnectionManager.hasActiveChatHandle()) {
                RealtimeConnectionManager.start(current)
            }
        } else if (!keepAliveEnabled() || (!serviceRunning && !serviceStarting)) {
            RealtimeConnectionManager.stop()
        } else if (current != null && !RealtimeConnectionManager.hasActiveChatHandle()) {
            RealtimeConnectionManager.start(current)
        }
        reconcileService()
    }

    fun ensure(handle: Long, userName: String) {
        val next = RealtimeSession(handle, userName)
        if (session == next && RealtimeConnectionManager.hasActiveChatHandle()) return
        session = next
        if (!foreground && !keepAliveEnabled()) return
        runCatching { RealtimeConnectionManager.start(next) }
            .onFailure { _status.value = KeepAliveStatus.Error }
        reconcileService()
    }

    fun onKeepAlivePrefChanged() {
        reconcileService()
        val current = session
        if (!foreground && !keepAliveEnabled()) {
            RealtimeConnectionManager.stop()
            return
        }
        if (current != null &&
            (foreground || keepAliveEnabled()) &&
            !RealtimeConnectionManager.hasActiveChatHandle()
        ) {
            RealtimeConnectionManager.start(current)
        }
    }

    fun onServiceStarted() {
        serviceStarting = false
        serviceRunning = true
        _status.value = KeepAliveStatus.Running
        appContext?.let { RealtimeNotifier.cancelKeepAliveRestoreNotice(it) }
        session?.let { if (!RealtimeConnectionManager.hasActiveChatHandle()) RealtimeConnectionManager.start(it) }
    }

    fun onServiceStopped(reason: KeepAliveStopReason) {
        serviceStarting = false
        serviceRunning = false
        if (!foreground && reason != KeepAliveStopReason.User) RealtimeConnectionManager.stop()
        _status.value = when (reason) {
            KeepAliveStopReason.Timeout -> KeepAliveStatus.StoppedBySystem
            KeepAliveStopReason.NoSession -> KeepAliveStatus.NoSession
            KeepAliveStopReason.Error -> KeepAliveStatus.Error
            KeepAliveStopReason.User,
            KeepAliveStopReason.System,
            -> KeepAliveStatus.Stopped
        }
    }

    fun requestForegroundRestore() {
        val context = appContext ?: return
        if (!keepAliveEnabled() || serviceRunning || serviceStarting || foreground) return
        _status.value = KeepAliveStatus.StoppedBySystem
        val posted = runCatching {
            RealtimeNotifier.notify(context, RealtimeNotifier.KEEPALIVE_RESTORE_NOTIFICATION_ID,
                "后台在线已暂停", "点按打开摸鱼派，恢复后台消息提醒。",
                RealtimeNavTarget.Notice, RealtimeNotifier.MessageCategory.System)
        }.getOrDefault(false)
        if (foreground || serviceRunning) RealtimeNotifier.cancelKeepAliveRestoreNotice(context)
        else if (!posted) _status.value = KeepAliveStatus.Error
    }

    fun onNotificationChannelsReset() {
        val context = appContext ?: return
        if (keepAliveEnabled()) {
            RealtimeKeepAliveService.refresh(context)
        }
    }

    fun onNetworkAvailable() { lifecycle.launch { handleNetworkAvailable() } }

    private fun handleNetworkAvailable() {
        val current = session ?: return
        if (!foreground && !(keepAliveEnabled() && serviceRunning)) return
        val now = System.currentTimeMillis()
        if (now - lastNetworkRestartAt < NETWORK_RESTART_INTERVAL_MS) return
        lastNetworkRestartAt = now
        RealtimeConnectionManager.restart()
        if (!RealtimeConnectionManager.hasActiveChatHandle()) {
            RealtimeConnectionManager.start(current)
        }
    }

    private fun reconcileService() {
        val context = appContext ?: return
        val shouldRun = keepAliveEnabled() && session != null
        if (!shouldRun) {
            RealtimeNotifier.cancelKeepAliveRestoreNotice(context)
            if (serviceRunning) {
                RealtimeKeepAliveService.stop(context)
                serviceRunning = false
            }
            serviceStarting = false
            _status.value = KeepAliveStatus.Stopped
            return
        }
        if (serviceRunning || serviceStarting || !foreground) return
        serviceStarting = true
        _status.value = KeepAliveStatus.Starting
        if (!RealtimeKeepAliveService.start(context)) {
            serviceStarting = false
            _status.value = KeepAliveStatus.Error
        }
    }

    private fun stopEverything() {
        RealtimeConnectionManager.stop()
        appContext?.let { RealtimeKeepAliveService.stop(it) }
        serviceRunning = false
        serviceStarting = false
        _status.value = KeepAliveStatus.Stopped
    }

    private fun keepAliveEnabled(): Boolean {
        val context = appContext ?: return false
        return SessionStore(context).getNotificationPrefs().keepAlive
    }

    private const val NETWORK_RESTART_INTERVAL_MS = 5_000L
}
