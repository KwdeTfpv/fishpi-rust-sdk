package dev.fishpi.mobile.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.net.Uri
import android.os.CancellationSignal
import android.webkit.MimeTypeMap
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.AccountRepository
import dev.fishpi.mobile.data.account.accountData
import dev.fishpi.mobile.utils.CHAT_UPLOAD_MAX_BYTES
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class AttachmentUpload(
    val id: Long,
    val previewUri: Uri,
    val isVideo: Boolean,
    val status: Status = Status.Uploading,
    val uploaded: UploadedChatFile? = null,
    val error: String? = null,
    val progress: Int = -2,
    val canRetry: Boolean = false,
) {
    enum class Status { Uploading, Done, Failed }
    val isTerminal: Boolean get() = status != Status.Uploading
}

private class PickFailure(message: String) : Exception(message)
private fun reject(message: String): Nothing = throw PickFailure(message)

internal class AttachmentUploadQueue private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val accounts = AccountRepository.get(context).accounts
    private val concurrency = Semaphore(2)
    private val next = AtomicLong(1)
    private val partitions = HashMap<Long, MutableStateFlow<Map<Long, AttachmentUpload>>>()
    private val inactive = MutableStateFlow<Map<Long, AttachmentUpload>>(emptyMap()).asStateFlow()
    @Synchronized fun uploads(handle: Long): StateFlow<Map<Long, AttachmentUpload>> =
        if (accounts.value.current?.handle != handle) inactive else partition(handle).asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun stream(handle: Long): Flow<Map<Long, AttachmentUpload>> =
        accounts.map { it.current?.handle }.distinctUntilChanged().flatMapLatest { current ->
            if (current == handle) partition(handle) else inactive
        }
    @Synchronized private fun partition(handle: Long) = partitions.getOrPut(handle) { MutableStateFlow(emptyMap()) }
    private data class Owner(val handle: Long, val signal: CancellationSignal, val job: Job)
    private val owners = HashMap<Long, Owner>()

    init {
        scope.launch {
            val stale = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
            File(context.cacheDir, "chat_uploads").listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < stale && CAMERA.matches("/cache/chat_uploads/${file.name}")) {
                    runCatching { file.delete() }
                }
            }
        }
        scope.launch {
            accounts.collect {
                synchronized(this@AttachmentUploadQueue) {
                    val active = accounts.value.current?.handle
                    owners.toList().forEach { (id, owner) -> if (owner.handle != active) remove(owner.handle, id) }
                    partitions.keys.retainAll { it == active }
                }
            }
        }
    }

    @Synchronized fun ownsCamera(uri: Uri): Boolean = isCameraUri(context, uri) &&
        partitions.values.any { map -> map.value.values.any { it.previewUri == uri } }

    @Synchronized fun enqueue(handle: Long, uri: Uri, isVideo: Boolean): Long {
        check(accounts.value.current?.handle == handle) { "账号已切换，请重新选择附件" }
        check(isUploadUri(context, uri, allowCamera = true)) { "不可上传该文件来源" }
        val id = next.getAndIncrement()
        start(handle, AttachmentUpload(id, uri, isVideo))
        return id
    }

    @Synchronized fun retry(handle: Long, id: Long) {
        if (accounts.value.current?.handle != handle || owners[id]?.handle != handle) return
        val record = partitions[handle]?.value?.get(id)?.takeIf { it.canRetry && it.status == AttachmentUpload.Status.Failed } ?: return
        start(handle, record.copy(status = AttachmentUpload.Status.Uploading, progress = -2, canRetry = false, error = null))
    }

    @Synchronized fun remove(handle: Long, id: Long) {
        if (owners[id]?.handle != handle) return
        val preview = partitions[handle]?.value?.get(id)?.previewUri
        owners.remove(id)?.let { owner ->
            owner.job.cancel()
            MediaLibraryNative.closeUpload(owner.handle, id)
            scope.launch { owner.signal.cancel() }
        }
        partitions[handle]?.update { it - id }
        if (preview != null && isCameraUri(context, preview) && partitions.values.none { map -> map.value.values.any { it.previewUri == preview } }) {
            scope.launch { runCatching { context.contentResolver.delete(preview, null, null) } }
        }
    }
    @Synchronized fun remove(handle: Long, ids: Collection<Long>) { ids.forEach { remove(handle, it) } }
    suspend fun awaitSettled(handle: Long, ids: Collection<Long>) {
        val watched = ids.toSet()
        uploads(handle).first { snapshot -> watched.all { snapshot[it]?.isTerminal != false } }
    }

    private fun start(handle: Long, record: AttachmentUpload) {
        val id = record.id
        val signal = CancellationSignal()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            concurrency.withPermit {
                var entered = false
                var percent = -2
                var result: AttachmentUpload
                try {
                    synchronized(this@AttachmentUploadQueue) {
                        if (owners[id]?.signal !== signal || accounts.value.current?.handle != handle) throw CancellationException()
                        accountData(MediaLibraryNative.openUpload(handle, id))
                        entered = true
                    }
                    val uploaded = coroutineScope {
                        val poll = launch {
                            while (isActive) {
                                val value = MediaLibraryNative.uploadProgress(handle, id)
                                if (value >= -1) updateIfOwned(handle, id, signal) { it.copy(progress = value) }
                                delay(175)
                            }
                        }
                        try { transfer(handle, record, signal) } finally { poll.cancel() }
                    }
                    result = record.copy(status = AttachmentUpload.Status.Done, uploaded = uploaded, progress = 100)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (entered) percent = MediaLibraryNative.uploadProgress(handle, id)
                    val known = percent < 0 || e is PickFailure
                    val permission = e is AccountFailure && (e.status in listOf(401, 403) || e.kind == "expired" || e.code == "insufficient_scope")
                    val hint = when {
                        !known -> "上传结果未知，请先核对；不会自动重传"
                        permission -> "请重新登录并确认有上传权限"
                        e is PickFailure -> e.message
                        e is AccountFailure && e.retryAfter != null -> "服务限流，请在 ${e.retryAfter} 秒后重试"
                        else -> "未能读取附件或取得上传票据"
                    }
                    result = record.copy(status = AttachmentUpload.Status.Failed, error = hint, canRetry = known && !permission)
                } finally {
                    if (entered) MediaLibraryNative.closeUpload(handle, id)
                }
                updateIfOwned(handle, id, signal) { result }
            }
        }
        owners[id] = Owner(handle, signal, job)
        partition(handle).update { it + (id to record) }
        job.start()
    }

    @Synchronized private fun updateIfOwned(handle: Long, id: Long, signal: CancellationSignal, update: (AttachmentUpload) -> AttachmentUpload) {
        if (accounts.value.current?.handle != handle || owners[id]?.signal !== signal) return
        partitions[handle]?.update { all -> all[id]?.let { all + (id to update(it)) } ?: all }
    }

    private suspend fun transfer(handle: Long, record: AttachmentUpload, signal: CancellationSignal): UploadedChatFile {
        val uri = record.previewUri
        val resolver = context.contentResolver
        if (!isUploadUri(context, uri, allowCamera = true)) reject("请选择系统选择器中的文件")
        val mime = resolver.getType(uri)?.lowercase()?.takeIf(MIME::matches) ?: "application/octet-stream"
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.takeIf(EXT::matches) ?: "bin"
        val name = "attachment-${UUID.randomUUID()}.$ext"
        val temp = File.createTempFile("upload-", null, context.cacheDir)
        try {
            RandomAccessFile(temp, "rw").use { local ->
                if (!temp.delete()) reject("无法准备安全的临时空间")
                val asset = resolver.openAssetFileDescriptor(uri, "r", signal) ?: reject("无法打开选择的文件")
                asset.use {
                    if (asset.length > CHAT_UPLOAD_MAX_BYTES) reject("文件超过 20 MB 限制")
                    asset.createInputStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = runInterruptible { input.read(buf) }
                            if (count < 0) break
                            total += count
                            if (total > CHAT_UPLOAD_MAX_BYTES) reject("文件超过 20 MB 限制")
                            if (count > 0) local.write(buf, 0, count) else reject("无法读取附件")
                        }
                        if (total == 0L) reject("不能上传空文件")
                    }
                }
                local.seek(0)
                currentCoroutineContext().ensureActive()
                val receipt = accountData(MediaLibraryNative.upload(handle, record.id, local, local.length(), name, mime))
                if (receipt.optBoolean("rejected")) reject("服务端拒绝了此文件，可重选或手动重试")
                val url = receipt.getString("url")
                val prefix = when {
                    mime.startsWith("image/") -> "![图片]"
                    mime.startsWith("video/") -> "[视频]"
                    else -> "[附件]"
                }
                return UploadedChatFile(url, "$prefix($url)")
            }
        } finally { temp.delete() }
    }

    companion object {
        private val MIME = Regex("[a-z0-9][a-z0-9.+-]{0,63}/[a-z0-9][a-z0-9.+-]{0,95}")
        private val EXT = Regex("[a-z0-9]{1,10}")
        private val CAMERA = Regex("/cache/chat_uploads/fishpi-camera-[A-Za-z0-9_-]+\\.jpg")
        private val AUTHORITY = Regex("[A-Za-z0-9_.-]+")
        private fun isCameraUri(context: Context, uri: Uri): Boolean = uri.scheme == "content" &&
            uri.encodedAuthority == "${context.packageName}.fileprovider" && uri.query == null && uri.fragment == null && CAMERA.matches(uri.encodedPath.orEmpty())
        fun isUploadUri(context: Context, uri: Uri, allowCamera: Boolean): Boolean {
            val authority = uri.encodedAuthority ?: return false
            if (uri.scheme != "content" || !AUTHORITY.matches(authority) || uri.fragment != null) return false
            if (authority == "${context.packageName}.fileprovider") return allowCamera && isCameraUri(context, uri)
            return context.checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED &&
                context.packageManager.resolveContentProvider(authority, 0)?.applicationInfo?.uid != context.applicationInfo.uid
        }
        @Volatile private var instance: AttachmentUploadQueue? = null
        fun shared(context: Context): AttachmentUploadQueue = instance ?: synchronized(this) {
            instance ?: AttachmentUploadQueue(context.applicationContext).also { instance = it }
        }
    }
}
