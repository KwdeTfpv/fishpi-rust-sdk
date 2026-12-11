package dev.fishpi.mobile.platform

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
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
    val cleaned = segment.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_").trim().take(120)
    return cleaned.ifBlank { "download" }
}

internal fun enqueueFileDownload(context: Context, raw: String): Boolean {
    val url = absoluteBrowserUrl(raw) ?: return false
    val name = downloadFileName(url)
    val host = Uri.parse(url).host.orEmpty()
    val request = DownloadManager.Request(Uri.parse(url))
        .setTitle(name)
        .setDescription(if (host.isBlank()) "文件下载" else "来自 $host")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setAllowedOverMetered(true)
        .setAllowedOverRoaming(false)
    mimeTypeOf(name)?.let { request.setMimeType(it) }
    val manager = context.getSystemService(DownloadManager::class.java) ?: return false
    return runCatching { manager.enqueue(request) }.isSuccess
}

private fun mimeTypeOf(fileName: String): String? {
    val extension = fileName.substringAfterLast('.', "").lowercase()
    if (extension.isEmpty()) return "application/octet-stream"
    DownloadableMimeTypes[extension]?.let { return it }
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
}
