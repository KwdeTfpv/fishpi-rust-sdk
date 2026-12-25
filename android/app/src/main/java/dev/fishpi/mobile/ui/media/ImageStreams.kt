package dev.fishpi.mobile.ui.media

import android.content.Context
import android.os.CancellationSignal
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val MaxImageBytes = 32L * 1024 * 1024
private const val ImageTimeoutMillis = 60_000L
private val imageClient by lazy {
    OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(ImageTimeoutMillis, TimeUnit.MILLISECONDS).build()
}

internal suspend fun Context.copyImage(source: String, openOutput: () -> OutputStream) = withContext(Dispatchers.IO) {
    withTimeoutOrNull(ImageTimeoutMillis) {
        suspendCancellableCoroutine<Unit> { continuation ->
            val signal = CancellationSignal()
            val input = AtomicReference<InputStream?>()
            val output = AtomicReference<OutputStream?>()
            val local = source.startsWith("content:", ignoreCase = true)
            val request = if (local) null else imageClient.newCall(Request.Builder().url(source).header("Accept", "image/*").build())
            continuation.invokeOnCancellation {
                Dispatchers.IO.dispatch(kotlin.coroutines.EmptyCoroutineContext) {
                    runCatching { request?.cancel() }
                    runCatching { signal.cancel() }
                    runCatching { input.getAndSet(null)?.close() }
                    runCatching { output.getAndSet(null)?.close() }
                }
            }
            fun transfer(stream: InputStream, expected: Long) {
                if (expected > MaxImageBytes) throw IOException("图片超过 32 MiB，无法保存或分享")
                input.set(stream)
                if (!continuation.isActive) return
                openOutput().use { sink ->
                    output.set(sink)
                    val buffer = ByteArray(32 * 1024)
                    var size = 0L
                    while (continuation.isActive) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        size += count
                        if (size > MaxImageBytes) throw IOException("图片超过 32 MiB，无法保存或分享")
                        if (!continuation.isActive) return
                        sink.write(buffer, 0, count)
                    }
                    if (size == 0L || (expected >= 0 && size != expected)) throw IOException("图片数据不完整")
                }
            }
            try {
                if (request == null) {
                    val descriptor = contentResolver.openAssetFileDescriptor(source.toUri(), "r", signal)
                        ?: throw IOException("无法读取图片")
                    descriptor.use { file -> file.createInputStream().use { transfer(it, file.length) } }
                } else {
                    request.execute().use { response ->
                        if (!response.isSuccessful) throw IOException("图片下载失败：HTTP ${response.code}")
                        val body = response.body ?: throw IOException("未收到图片")
                        if (body.contentType()?.type?.equals("image", true) == false) throw IOException("图片地址返回了非图片内容")
                        body.byteStream().use { transfer(it, body.contentLength()) }
                    }
                }
                continuation.resume(Unit)
            } catch (e: Exception) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }
    } ?: throw IOException("图片传输超时，请重试")
}

internal fun Context.imageExtensionOf(source: String): String {
    if (source.startsWith("content:", ignoreCase = true)) {
        return when (contentResolver.getType(source.toUri()).orEmpty().lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            else -> "jpg"
        }
    }
    return source.substringBefore('?').substringAfterLast('.', "jpg").lowercase()
        .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") } ?: "jpg"
}

internal suspend fun <T> Context.withSharedImage(source: String, publish: (android.net.Uri) -> T): T {
    var cached: File? = null
    var published = false
    try {
        val uri = withContext(Dispatchers.IO) {
            cleanupSharedImageCache()
            val dir = File(cacheDir, "shared-images").apply { mkdirs() }
            val file = File.createTempFile("image-", ".${imageExtensionOf(source)}", dir)
            cached = file
            copyImage(source) { file.outputStream() }
            androidx.core.content.FileProvider.getUriForFile(this@withSharedImage, "$packageName.fileprovider", file)
        }
        return publish(uri).also { published = true }
    } finally {
        if (!published) withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { cached?.delete() }
    }
}

internal fun Context.cleanupSharedImageCache(
    maxAgeMillis: Long = 7L * 24L * 60L * 60L * 1000L,
    maxFiles: Int = 50,
) {
    val directory = File(cacheDir, "shared-images")
    val files = directory.listFiles()?.sortedByDescending { it.lastModified() } ?: return
    val now = System.currentTimeMillis()
    files.forEachIndexed { index, file ->
        if (index >= maxFiles || now - file.lastModified() > maxAgeMillis) file.delete()
    }
}
