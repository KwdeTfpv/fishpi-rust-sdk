package dev.fishpi.mobile.data

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class UpdateDownloadCache(context: Context, info: ReleaseUpdateInfo) {
    private val digest = info.sha256.lowercase()
    val size = info.sizeBytes

    init {
        require(validDigest(info.sha256)) { "缺少有效的安装包校验信息" }
        require(size > 0L) { "缺少有效的安装包大小" }
        require(size <= MaxApkBytes) { "安装包超过 200 MiB" }
    }

    private val directory = File(context.cacheDir, "updates")
    private val apk = File(directory, "$digest-$size.apk")
    private val part = File(directory, "$digest-$size.part")

    val offset: Long get() = part.length()
    val downloadedBytes: Long
        get() = if (apk.isFile && apk.length() == size) size else offset.takeIf { it in 1L..size } ?: 0L

    fun discard() {
        part.remove()
        apk.remove()
    }

    fun resetPartial() = part.remove()

    private fun File.remove() {
        check(!exists() || delete() || !exists()) { "无法清除安装包缓存" }
    }

    suspend fun verifiedApk(): File {
        check(apk.isFile) { "安装包已被清理，请重新下载" }
        if (!matches(apk)) {
            apk.remove()
            error("安装包校验失败，请重新下载")
        }
        apk.setLastModified(System.currentTimeMillis())
        return apk
    }

    suspend fun prepare(): File? {
        check(directory.isDirectory || directory.mkdirs()) { "无法创建更新目录" }
        val expiry = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)
        directory.listFiles()?.forEach { file ->
            if (file != apk && file != part && file.isFile && file.lastModified() in 1L until expiry &&
                (CacheName.matches(file.name) || file.name == "fishpi-update.apk")
            ) {
                file.delete()
            }
        }
        if (matches(apk)) {
            part.delete()
            apk.setLastModified(System.currentTimeMillis())
            return apk
        }
        apk.remove()
        if (offset > size) resetPartial()
        if (offset == size) return finish()
        checkSpace()
        return null
    }

    fun checkSpace() {
        check(directory.usableSpace >= size - offset + 4L * 1024 * 1024) { "存储空间不足，请清理后重试" }
    }

    fun writer(start: Long): FileOutputStream = disk {
        check(start == 0L || offset == start) { "下载缓存已变化，请重试" }
        FileOutputStream(part, start > 0L)
    }

    suspend fun finish(): File? {
        if (!matches(part)) {
            resetPartial()
            return null
        }
        check(part.renameTo(apk)) { "无法保存已校验的安装包" }
        apk.setLastModified(System.currentTimeMillis())
        return apk
    }

    private suspend fun matches(file: File): Boolean {
        if (!file.isFile || file.length() != size) return false
        val context = currentCoroutineContext()
        val sha256 = MessageDigest.getInstance("SHA-256")
        disk {
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    context.ensureActive()
                    val count = input.read(buffer)
                    if (count == -1) break
                    sha256.update(buffer, 0, count)
                }
            }
        }
        return sha256.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) } == digest
    }

    inline fun <T> disk(block: () -> T): T = try {
        block()
    } catch (failure: IOException) {
        checkSpace()
        throw IllegalStateException("读写安装包失败，请检查存储空间", failure)
    }

    private companion object {
        val CacheName = Regex("""[0-9a-f]{64}-[0-9]+\.(apk|part)""")
    }
}
