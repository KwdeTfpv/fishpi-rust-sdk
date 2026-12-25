package dev.fishpi.mobile.ui.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException

internal suspend fun Context.saveImageToGallery(source: String): String {
    val extension = imageExtensionOf(source)
    val mime = when (extension) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }
    val name = "FishPi-${System.currentTimeMillis()}.$extension"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/FishPi")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("无法创建图片文件")
        try {
            copyImage(source) { resolver.openOutputStream(uri) ?: throw IOException("无法写入图片文件") }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            if (resolver.update(uri, values, null, null) != 1) throw IOException("无法将图片发布到相册")
        } catch (error: Throwable) {
            resolver.delete(uri, null, null)
            throw error
        }
        return name
    }
    val directory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "FishPi").apply { mkdirs() }
    val file = File.createTempFile("FishPi-", ".$extension", directory)
    try {
        copyImage(source) { file.outputStream() }
        MediaScannerConnection.scanFile(this, arrayOf(file.absolutePath), arrayOf(mime), null)
        return file.name
    } catch (error: Throwable) {
        file.delete()
        throw error
    }
}
