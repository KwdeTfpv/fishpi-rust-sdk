package dev.fishpi.mobile.utils

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

internal const val CHAT_UPLOAD_MAX_BYTES: Long = 20L * 1024L * 1024L

internal fun Context.uriDisplayName(uri: Uri): String? {
    return runCatching {
        contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
    }.getOrNull()
        ?: uri.lastPathSegment
}

internal fun Context.createCacheFile(
    directoryName: String,
    prefix: String,
    extension: String = "jpg",
): File {
    val dir = File(cacheDir, directoryName).apply { mkdirs() }
    val safeExt = extension.trim().trimStart('.').ifBlank { "jpg" }
    return File.createTempFile("fishpi-$prefix-", ".$safeExt", dir)
}
