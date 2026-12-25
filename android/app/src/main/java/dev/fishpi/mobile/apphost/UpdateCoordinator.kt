package dev.fishpi.mobile.apphost

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.data.ReleaseUpdateInfo
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.data.UpdateChannel
import dev.fishpi.mobile.data.UpdateChecker
import dev.fishpi.mobile.data.UpdateDownloader
import dev.fishpi.mobile.data.UpdateInstaller
import dev.fishpi.mobile.data.UpdateVerification
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class UpdatePhase { Available, Downloading, Paused, Failed, Ready, Installing }

internal data class UpdateUi(
    val info: ReleaseUpdateInfo,
    val phase: UpdatePhase = UpdatePhase.Available,
    val bytes: Long = 0,
    val speed: Long = 0,
    val selected: String? = null,
    val active: String? = null,
    val error: String? = null,
)

internal sealed interface UpdateAction {
    data object Start : UpdateAction
    data object Pause : UpdateAction
    data object Cancel : UpdateAction
    data object Hide : UpdateAction
    data object Install : UpdateAction
    data object Web : UpdateAction
    data class Select(val url: String?) : UpdateAction
}

internal class UpdateCoordinator(private val app: Context) {
    private val store = SessionStore(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val controls = Mutex()
    private var check: Job? = null
    private var transfer: Job? = null
    private var initialized = false
    private var openWhenRestored = false

    fun openTransfer() {
        if (state == null) openWhenRestored = true else open()
    }
    var state by mutableStateOf<UpdateUi?>(null)
        private set
    var visible by mutableStateOf(false)
        private set
    var checking by mutableStateOf(false)
        private set
    var history by mutableStateOf(false)
        private set
    var confirmation by mutableStateOf<Intent?>(null)
        private set
    var waitingForPermission by mutableStateOf<String?>(null)
        private set

    fun attach() {
        if (initialized) return
        initialized = true
        scope.launch {
            controls.withLock {
                val saved = withContext(Dispatchers.IO) { runCatching { UpdateChecker.restore(app) }.getOrNull() }
                if (saved != null) {
                    val restored = initial(saved)
                    state = when {
                        confirmation != null -> restored.copy(phase = UpdatePhase.Installing)
                        restored.phase == UpdatePhase.Available -> null
                        else -> restored
                    }
                    if (state?.phase == UpdatePhase.Paused) record("下载已暂停，可继续下载")
                    if (openWhenRestored) open()
                }
                openWhenRestored = false
                if (state == null && store.updateCheckDue() && !history && !checking) checkNow(false)
            }
        }
    }

    private suspend fun initial(info: ReleaseUpdateInfo): UpdateUi = withContext(Dispatchers.IO) {
        if (!info.canInstall) return@withContext UpdateUi(info)
        val bytes = UpdateDownloader.downloadedBytes(app, info)
        if (bytes == info.sizeBytes) {
            try {
                UpdateVerification(app).verifyApk(UpdateDownloader.verifiedApk(app, info), info)
                return@withContext UpdateUi(info, UpdatePhase.Ready, bytes)
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { return@withContext UpdateUi(info, UpdatePhase.Paused, UpdateDownloader.downloadedBytes(app, info)) }
        }
        if (bytes > 0) UpdateUi(info, UpdatePhase.Paused, bytes) else UpdateUi(info)
    }

    fun open() {
        if (state != null) {
            history = false
            visible = true
        }
    }

    fun hide() { visible = false }

    fun showHistory(show: Boolean) {
        if (show) {
            if (busy()) return
            check?.cancel()
        }
        history = show
    }

    private fun busy(): Boolean {
        if (state?.phase !in listOf(UpdatePhase.Downloading, UpdatePhase.Installing)) return false
        open()
        FishPiNotifier.show("请先暂停下载或完成安装")
        return true
    }

    fun changeChannel(channel: UpdateChannel) {
        if (channel == store.getUpdateChannel() || busy()) return
        check?.cancel()
        scope.launch {
            controls.withLock {
                if (busy()) return@withLock
                store.saveUpdateChannel(channel)
                state = null
                hide()
            }
        }
    }

    fun choose(info: ReleaseUpdateInfo) {
        if (busy()) return
        check?.cancel()
        history = false
        scope.launch {
            controls.withLock {
                if (busy()) return@withLock
                state = initial(info)
                open()
            }
        }
    }

    fun checkNow(manual: Boolean = true) {
        if (busy()) return
        if (manual) FishPiNotifier.show("正在检查更新…")
        check?.cancel()
        val channel = store.getUpdateChannel()
        check = scope.launch {
            checking = true
            try {
                val result = withContext(Dispatchers.IO) { UpdateChecker.checkForUpdate(app, channel, manual) }
                controls.withLock {
                    if (channel != store.getUpdateChannel()) return@withLock
                    store.recordUpdateCheck(result.message, result.fresh)
                    val info = result.info
                    if (info != null && !history && !busy()) {
                        state = initial(info).copy(error = result.message.takeUnless { result.fresh })
                        open()
                    } else if (manual) FishPiNotifier.show(result.message)
                }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                if (channel == store.getUpdateChannel()) {
                    val message = "检查失败：${error.message ?: "网络异常"}"
                    store.recordUpdateCheck(message, false)
                    if (manual) FishPiNotifier.error(message)
                }
            } finally {
                if (check == coroutineContext[Job]) checking = false
            }
        }
    }

    fun control(action: UpdateAction) {
        val target = state?.info ?: return
        check?.cancel()
        scope.launch {
            controls.withLock {
                val current = state?.takeIf { it.info == target } ?: return@withLock
                if (!target.canInstall || current.phase == UpdatePhase.Installing) return@withLock
                when (action) {
                    UpdateAction.Start -> if (current.phase !in listOf(UpdatePhase.Ready, UpdatePhase.Downloading)) start(current)
                    UpdateAction.Pause -> if (current.phase == UpdatePhase.Downloading) {
                        transfer?.cancelAndJoin()
                        state = current.copy(phase = UpdatePhase.Paused, bytes = bytes(target), speed = 0)
                        record("下载已暂停")
                    }
                    UpdateAction.Cancel -> {
                        transfer?.cancelAndJoin()
                        try {
                            withContext(Dispatchers.IO) { UpdateDownloader.discard(app, target) }
                            record("已取消并删除下载文件")
                            UpdateChecker.rememberTransfer(app, null)
                            state = null
                            hide()
                        } catch (error: Exception) {
                            state = current.copy(phase = UpdatePhase.Failed, speed = 0, error = error.message)
                        }
                    }
                    is UpdateAction.Select -> {
                        if (action.url != null && action.url !in target.urls) return@withLock
                        val selected = current.copy(selected = action.url, active = null)
                        if (current.phase == UpdatePhase.Downloading) {
                            transfer?.cancelAndJoin()
                            start(selected)
                        } else state = selected
                    }
                    else -> Unit
                }
            }
        }
    }

    private suspend fun bytes(info: ReleaseUpdateInfo) = withContext(Dispatchers.IO) { UpdateDownloader.downloadedBytes(app, info) }

    private fun start(current: UpdateUi) {
        val info = current.info
        UpdateChecker.rememberTransfer(app, info)
        state = current.copy(phase = UpdatePhase.Downloading, speed = 0, active = null, error = null)
        record("正在下载")
        UpdateDownloadService.start(app)
        transfer = scope.launch {
            val job = coroutineContext[Job]
            try {
                withContext(Dispatchers.IO) {
                    val sources = current.selected?.let(::listOf) ?: info.urls
                    val file = UpdateDownloader.download(app, info, sources) { url, count, rate ->
                        scope.launch {
                            if (transfer === job && job?.isActive == true) {
                                state = state?.copy(active = url, bytes = count, speed = rate)
                            }
                        }
                    }
                    try { UpdateVerification(app).verifyApk(file, info) }
                    catch (error: Exception) {
                        UpdateDownloader.discard(app, info)
                        throw error
                    }
                }
                state = state?.copy(phase = UpdatePhase.Ready, bytes = info.sizeBytes, speed = 0)
                record("已校验，等待安装")
                if (!visible) FishPiNotifier.show("${info.tagName} 已下载，点此安装", onLocate = ::open)
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                val message = error.message ?: "下载失败，请稍后重试"
                state = state?.copy(phase = UpdatePhase.Failed, bytes = bytes(info), speed = 0, error = message)
                record(message)
                if (!visible) FishPiNotifier.show(message, onLocate = ::open)
            }
        }
    }

    fun permissionRequested() {
        waitingForPermission = state?.info?.sha256
        record("等待允许安装未知应用")
    }

    fun permissionResult(allowed: Boolean) {
        val expected = waitingForPermission ?: return
        waitingForPermission = null
        if (state?.info?.sha256 != expected) return
        if (allowed) install() else installError("未允许安装未知应用，可授权后重试")
    }

    fun install() {
        val current = state?.takeIf { it.phase == UpdatePhase.Ready } ?: return
        check?.cancel()
        state = current.copy(phase = UpdatePhase.Installing, error = null)
        record("正在准备安装")
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val apk = UpdateDownloader.verifiedApk(app, current.info)
                    UpdateVerification(app).verifyApk(apk, current.info)
                    UpdateInstaller.install(app, apk, current.info)
                }
            } catch (error: Exception) {
                val missing = bytes(current.info) != current.info.sizeBytes
                installError(error.message ?: "无法启动安装，请重试", missing)
            }
        }
    }

    fun confirm(intent: Intent) {
        confirmation = intent
        record("等待系统安装确认")
    }

    fun confirmed() { confirmation = null }

    fun installed() {
        confirmation = null
        state = null
        hide()
    }

    fun installError(message: String, missing: Boolean = false) {
        confirmation = null
        waitingForPermission = null
        state = state?.copy(phase = if (missing) UpdatePhase.Failed else UpdatePhase.Ready,
            bytes = if (missing) 0 else state?.bytes ?: 0, error = message)
        record(message)
        if (!visible) FishPiNotifier.show(message, onLocate = ::open)
    }

    private fun record(message: String) {
        val tag = state?.info?.tagName ?: return
        store.recordUpdateDownload("$tag · $message")
    }
}
