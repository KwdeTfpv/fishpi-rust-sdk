package dev.fishpi.mobile.platform

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.fishpi.mobile.FishPiNotifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import android.webkit.MimeTypeMap
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val DownloadableExtensions = setOf(
    "apk", "apks", "xapk", "zip", "rar", "7z", "tar", "gz", "tgz", "jar", "bin", "iso", "dmg", "exe",
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "md", "epub",
)

private val DownloadableMimeTypes = mapOf(
    "apk" to "application/vnd.android.package-archive",
    "apks" to "application/vnd.android.package-archive",
    "xapk" to "application/vnd.android.package-archive",
    "pdf" to "application/pdf",
    "zip" to "application/zip",
    "rar" to "application/vnd.rar",
    "7z" to "application/x-7z-compressed",
    "txt" to "text/plain",
    "csv" to "text/csv",
    "md" to "text/markdown",
    "epub" to "application/epub+zip",
)

internal fun isDownloadableFile(raw: String): Boolean {
    if (hasDownloadableExtension(raw)) return true
    val url = raw.trim().toHttpUrlOrNull() ?: return false
    return url.host == "file.fishpi.cn" && url.pathSegments.firstOrNull() == "f"
}

internal fun hasDownloadableExtension(raw: String): Boolean {
    val url = raw.trim().toHttpUrlOrNull() ?: return false
    if (url.host.isEmpty()) return false
    val extension = url.pathSegments.lastOrNull().orEmpty().substringAfterLast('.', "").lowercase()
    return extension in DownloadableExtensions
}

internal fun isInstallablePackage(raw: String): Boolean {
    val url = raw.trim().toHttpUrlOrNull() ?: return false
    val extension = url.pathSegments.lastOrNull().orEmpty().substringAfterLast('.', "").lowercase()
    return extension == "apk" || extension == "apks" || extension == "xapk"
}

internal fun downloadFileName(raw: String): String {
    val url = raw.trim().toHttpUrlOrNull() ?: return "download"
    val segment = url.pathSegments.lastOrNull().orEmpty()
    val cleaned = segment.replace(Regex("""[\\/:*?"<>|%#\u0000-\u001F\u202A-\u202E\u2066-\u2069]"""), "_")
        .trim { it.isWhitespace() || it == '.' }.ifBlank { "download" }
    val suffix = fileSuffix(cleaned)
    return cleaned.removeSuffix(suffix).take(64).trimEnd { it.isHighSurrogate() } + suffix
}

private fun fileSuffix(name: String): String = name.substringAfterLast('.', "")
    .takeIf { it.matches(Regex("[a-zA-Z0-9]{1,12}")) }?.let { ".$it" }.orEmpty()

private val downloadChanges = MutableStateFlow(0L)
private fun Context.records() = getSharedPreferences("public_downloads", Context.MODE_PRIVATE)

internal fun observeFileDownloads(context: Context) {
    val lifecycle = ProcessLifecycleOwner.get().lifecycle
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            downloadChanges.collectLatest {
                val manager = context.getSystemService(DownloadManager::class.java) ?: return@collectLatest
                val records = context.records()
                while (true) {
                    val pending = records.all
                    if (pending.isEmpty()) break
                    pending.forEach { (key, value) ->
                        val id = key.toLongOrNull() ?: return@forEach
                        val error = try {
                            val rows = manager.query(DownloadManager.Query().setFilterById(id)) ?: return@forEach
                            rows.use {
                                if (!it.moveToFirst()) "任务已取消或移除"
                                else when (it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                                    DownloadManager.STATUS_SUCCESSFUL -> null
                                    DownloadManager.STATUS_FAILED -> when (it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))) {
                                        DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "文件重名"
                                        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "存储空间不足"
                                        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "存储设备不可用"
                                        else -> "下载失败，请检查网络和链接"
                                    }
                                    else -> return@forEach
                                }
                            }
                        } catch (_: Exception) { return@forEach }
                        records.edit().remove(key).apply()
                        if (error == null) FishPiNotifier.success("已保存至下载目录：$value")
                        else FishPiNotifier.error("$value：$error，可重新打开链接重试")
                    }
                    delay(3000)
                }
            }
        }
    }
}

internal fun enqueueFileDownload(context: Context, raw: String): Boolean = runCatching {
    val url = absoluteBrowserUrl(raw) ?: return@runCatching false
    val original = downloadFileName(url)
    val suffix = fileSuffix(original)
    val name = "${original.removeSuffix(suffix)}-${UUID.randomUUID().toString().take(8)}$suffix"
    val host = Uri.parse(url).host.orEmpty()
    val request = DownloadManager.Request(Uri.parse(url))
        .setTitle(name)
        .setDescription(if (host.isBlank()) "文件下载" else "来自 $host")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setAllowedOverMetered(true)
        .setAllowedOverRoaming(false)
    mimeTypeOf(name)?.let { request.setMimeType(it) }
    val manager = context.getSystemService(DownloadManager::class.java) ?: return@runCatching false
    request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
    val records = context.records()
    val id = manager.enqueue(request)
    if (id <= 0L) return@runCatching false
    records.edit().putString(id.toString(), name).apply()
    downloadChanges.value = id
    true
}.getOrDefault(false)

private fun mimeTypeOf(fileName: String): String? {
    val extension = fileName.substringAfterLast('.', "").lowercase()
    if (extension.isEmpty()) return "application/octet-stream"
    DownloadableMimeTypes[extension]?.let { return it }
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
}
