package dev.fishpi.mobile.data

import android.content.Context
import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal object UpdateDownloader {
    private val contentRange = Regex("""bytes (\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.MINUTES)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    fun discard(context: Context, info: ReleaseUpdateInfo) = UpdateDownloadCache(context, info).discard()

    fun downloadedBytes(context: Context, info: ReleaseUpdateInfo): Long =
        UpdateDownloadCache(context, info).downloadedBytes

    suspend fun verifiedApk(context: Context, info: ReleaseUpdateInfo): File =
        UpdateDownloadCache(context, info).verifiedApk()

    suspend fun download(
        context: Context,
        info: ReleaseUpdateInfo,
        urls: List<String>,
        onProgress: (url: String, bytes: Long, speed: Long) -> Unit,
    ): File {
        val cache = UpdateDownloadCache(context, info)
        currentCoroutineContext().ensureActive()
        cache.prepare()?.let { return it }
        val health = context.getSharedPreferences("update-download", Context.MODE_PRIVATE)
        val preferred = health.getString("last-success-host", null)
        val sources = urls.distinct().mapNotNull { url ->
            val parsed = url.toHttpUrlOrNull() ?: return@mapNotNull null
            if (!parsed.isHttps || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return@mapNotNull null
            Source(url, parsed.host)
        }.sortedByDescending { it.host == preferred }
        check(sources.isNotEmpty()) { "没有可用的 HTTPS 下载地址" }

        var lastError: IOException? = null
        val retry = mutableListOf<Source>()
        for (round in 0..1) {
            if (round > 0) {
                if (retry.isEmpty()) break
                delay(800L)
            }
            for (source in if (round == 0) sources else retry) {
                currentCoroutineContext().ensureActive()
                try {
                    val apk = downloadFrom(cache, source.url, onProgress)
                    health.edit().putString("last-success-host", source.host).apply()
                    return apk
                } catch (failure: IOException) {
                    currentCoroutineContext().ensureActive()
                    lastError = failure
                    if (preferred == source.host) health.edit().remove("last-success-host").apply()
                    if (round == 0 && (failure !is SourceError || failure.retryable)) retry.add(source)
                }
            }
        }
        val reason = when (val failure = lastError) {
            is SourceError -> failure.message
            is SocketTimeoutException -> "连接超时，请稍后重试"
            else -> "网络连接中断，请检查网络后重试"
        }
        throw IllegalStateException("下载失败：$reason", lastError)
    }

    private suspend fun downloadFrom(
        cache: UpdateDownloadCache,
        url: String,
        onProgress: (String, Long, Long) -> Unit,
    ): File {
        var start = cache.offset
        while (true) {
            currentCoroutineContext().ensureActive()
            cache.checkSpace()
            onProgress(url, start, 0L)
            try {
                transfer(cache, url, start, onProgress)
            } catch (failure: InvalidRange) {
                if (start == 0L) throw failure
                start = 0L
                continue
            } catch (failure: IOException) {
                currentCoroutineContext().ensureActive()
                if (cache.offset >= cache.size) cache.resetPartial()
                throw failure
            }
            currentCoroutineContext().ensureActive()
            cache.finish()?.let {
                onProgress(url, cache.size, 0L)
                return it
            }
            if (start == 0L) throw SourceError("安装包校验失败，请更换下载源")
            start = 0L
        }
    }

    private suspend fun transfer(
        cache: UpdateDownloadCache,
        url: String,
        start: Long,
        onProgress: (String, Long, Long) -> Unit,
    ) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "FishPi-Mobile-Android")
            .header("Accept-Encoding", "identity")
            .apply { if (start > 0L) header("Range", "bytes=$start-") }
            .build()
        val call = client.newCall(request)
        suspendCancellableCoroutine<Unit> { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            continuation.resumeWith(runCatching {
                call.execute().use { response ->
                    val offset = response.validatedOffset(start, cache.size)
                    continuation.context.ensureActive()
                    if (offset != start) onProgress(url, offset, 0L)
                    response.writeTo(cache, offset, continuation.context) { bytes, speed ->
                        onProgress(url, bytes, speed)
                    }
                }
            })
        }
    }

    private fun Response.writeTo(
        cache: UpdateDownloadCache,
        offset: Long,
        context: CoroutineContext,
        report: (Long, Long) -> Unit,
    ) {
        val input = body?.byteStream() ?: throw SourceError("下载响应为空")
        val buffer = ByteArray(64 * 1024)
        var bytes = offset
        var lastBytes = offset
        var lastTime = SystemClock.elapsedRealtime()
        cache.writer(offset).use { output ->
            while (true) {
                context.ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                if (bytes + count > cache.size) throw SourceError("安装包超出声明大小")
                cache.disk { output.write(buffer, 0, count) }
                bytes += count
                val now = SystemClock.elapsedRealtime()
                val elapsed = now - lastTime
                if (elapsed >= 400L) {
                    report(bytes, (bytes - lastBytes) * 1000L / elapsed)
                    lastBytes = bytes
                    lastTime = now
                }
            }
            if (bytes != cache.size) throw SourceError("安装包下载不完整", retryable = true)
        }
    }

    private fun Response.validatedOffset(start: Long, size: Long): Long {
        val offset = when (code) {
            200 -> {
                if (header("Content-Range") != null) throw InvalidRange()
                0L
            }
            206 -> {
                val range = contentRange.matchEntire(headers("Content-Range").singleOrNull().orEmpty())
                    ?.groupValues ?: throw InvalidRange()
                if (range[1].toLongOrNull() != start || range[2].toLongOrNull() != size - 1 ||
                    range[3].toLongOrNull() != size
                ) throw InvalidRange()
                start
            }
            416 -> throw InvalidRange()
            else -> throw SourceError("服务器返回 HTTP $code", retryable = code == 408 || code in 500..599)
        }
        if (headers("Content-Encoding").any { !it.equals("identity", ignoreCase = true) }) {
            throw SourceError("下载源返回了不支持的压缩格式")
        }
        if (headers("Content-Length").any { it.toLongOrNull() != size - offset }) throw InvalidRange()
        return offset
    }

    private data class Source(val url: String, val host: String)
    private open class SourceError(message: String, val retryable: Boolean = false) : IOException(message)
    private class InvalidRange : SourceError("下载源返回的安装包范围或大小不正确")
}
