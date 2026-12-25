package dev.fishpi.mobile.apphost

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.data.ReleaseUpdateInfo
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.data.UpdateChecker
import dev.fishpi.mobile.data.UpdateDownloader
import dev.fishpi.mobile.data.UpdateInstaller
import dev.fishpi.mobile.ui.components.FishPiDialog
import dev.fishpi.mobile.ui.components.FishPiDialogTitle
import dev.fishpi.mobile.ui.kit.KitTextAction
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val UpdateCheckIntervalMs = 24L * 60L * 60L * 1000L

@Composable
internal fun UpdateHost(store: SessionStore, content: @Composable (check: () -> Unit) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var updateInfo by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }
    var updateDismissed by remember { mutableStateOf(false) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var updateDownloadedBytes by remember { mutableStateOf(0L) }
    var updateTotalBytes by remember { mutableStateOf(-1L) }
    var updateDownloadError by remember { mutableStateOf<String?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    fun checkForUpdates(manual: Boolean) {
        if (isCheckingUpdate) {
            if (manual) FishPiNotifier.show("正在检查更新...")
            return
        }
        if (!manual) {
            val lastCheckedAt = store.getUpdateCheckAt()
            if (lastCheckedAt > 0 && System.currentTimeMillis() - lastCheckedAt < UpdateCheckIntervalMs) {
                return
            }
        }
        val channel = store.getUpdateChannel()
        isCheckingUpdate = true
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) { UpdateChecker.checkForUpdate(channel) }
            }.onSuccess { result ->
                if (channel != store.getUpdateChannel()) return@onSuccess
                val info = result.updateInfo
                updateDownloadError = null
                updateInfo = info
                val checkedAt = System.currentTimeMillis()
                store.saveUpdateCheckAt(checkedAt)
                if (info != null) {
                    store.saveUpdateCheckResult("发现新版本 ${info.tagName}")
                    updateDismissed = false
                    if (manual) FishPiNotifier.success("发现新版本 ${info.tagName}")
                } else {
                    val message = if (result.latestTagName.isBlank()) "暂无候选版" else "已是最新版本：${result.latestTagName}"
                    store.saveUpdateCheckResult(message)
                    if (manual) FishPiNotifier.show(message)
                }
            }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                if (channel != store.getUpdateChannel()) return@onFailure
                store.saveUpdateCheckAt(0L)
                store.saveUpdateCheckResult("检查失败：${it.message ?: "网络异常"}")
                if (manual) FishPiNotifier.error("检查更新失败：${it.message ?: "网络异常"}")
            }
            isCheckingUpdate = false
        }
    }
    LaunchedEffect(Unit) { checkForUpdates(manual = false) }
    content { checkForUpdates(manual = true) }
    val pendingUpdate = updateInfo
    if (pendingUpdate != null && !updateDismissed) {
        FishPiDialog(
            onDismissRequest = {
                if (!isDownloadingUpdate) updateDismissed = true
            },
        ) {
            FishPiDialogTitle("发现新版本 ${pendingUpdate.tagName}")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (isDownloadingUpdate) {
                    Text(
                        text = "正在下载 ${formatBytes(updateDownloadedBytes)}" +
                            if (updateTotalBytes > 0) " / ${formatBytes(updateTotalBytes)}" else "",
                    )
                    if (updateTotalBytes > 0) {
                        dev.fishpi.mobile.ui.kit.KitProgressBar(
                            progress = (updateDownloadedBytes.toFloat() / updateTotalBytes.toFloat()).coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    } else {
                        dev.fishpi.mobile.ui.kit.KitProgressBar(
                            progress = null,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                }
                if (!pendingUpdate.canInstall) {
                    Text("未取得有效的安装包校验信息，无法在应用内更新。请前往官方发布页查看。", color = MaterialTheme.colorScheme.error)
                }
                updateDownloadError?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Text(
                    text = pendingUpdate.changelog.ifBlank { "此版本暂无更新日志。" },
                    modifier = Modifier.padding(top = if (isDownloadingUpdate || updateDownloadError != null) 8.dp else 0.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KitTextAction(
                    label = if (isDownloadingUpdate) "下载中" else "稍后",
                    onClick = { updateDismissed = true },
                    enabled = !isDownloadingUpdate,
                )
                KitTextAction(
                    label = when {
                        !pendingUpdate.canInstall -> "前往发布页"
                        isDownloadingUpdate -> "下载中..."
                        updateDownloadError != null -> "重试"
                        else -> "立即更新"
                    },
                    enabled = !isDownloadingUpdate,
                    onClick = {
                        if (isDownloadingUpdate) return@KitTextAction
                        if (!pendingUpdate.canInstall) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.releasePage(pendingUpdate))))
                            }.onSuccess { updateDismissed = true }
                                .onFailure { updateDownloadError = "请检查浏览器设置，无法打开官方发布页。" }
                            return@KitTextAction
                        }
                        if (!context.packageManager.canRequestPackageInstalls()) {
                            store.saveUpdateDownloadAt(System.currentTimeMillis())
                            store.saveUpdateDownloadResult("未允许安装未知应用")
                            FishPiNotifier.error("请先允许安装未知应用")
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            }
                            return@KitTextAction
                        }
                        isDownloadingUpdate = true
                        updateDownloadError = null
                        updateDownloadedBytes = 0L
                        updateTotalBytes = -1L
                        scope.launch {
                            val downloaded = runCatching {
                                withContext(Dispatchers.IO) {
                                    UpdateDownloader.downloadApk(
                                        context = context,
                                        urls = pendingUpdate.urls,
                                        expectedSha256 = pendingUpdate.sha256,
                                        onProgress = { downloadedBytes, totalBytes ->
                                            scope.launch(Dispatchers.Main.immediate) {
                                                updateDownloadedBytes = downloadedBytes
                                                updateTotalBytes = totalBytes
                                            }
                                        },
                                    )
                                }
                            }
                            downloaded.onSuccess { apk ->
                                updateDismissed = true
                                store.saveUpdateDownloadAt(System.currentTimeMillis())
                                val started = runCatching {
                                    withContext(Dispatchers.IO) { UpdateInstaller.install(context, apk) }
                                }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else false }
                                if (!started) {
                                    store.saveUpdateDownloadResult("安装启动失败")
                                    FishPiNotifier.error("安装启动失败，请手动安装")
                                } else {
                                    store.saveUpdateDownloadResult("已拉起安装器")
                                }
                            }.onFailure {
                                if (it is kotlinx.coroutines.CancellationException) throw it
                                updateDownloadError = it.message ?: "下载失败"
                                store.saveUpdateDownloadAt(System.currentTimeMillis())
                                store.saveUpdateDownloadResult("下载失败：${it.message ?: "未知错误"}")
                                FishPiNotifier.error(it.message ?: "下载失败")
                            }
                            isDownloadingUpdate = false
                        }
                    },
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}
