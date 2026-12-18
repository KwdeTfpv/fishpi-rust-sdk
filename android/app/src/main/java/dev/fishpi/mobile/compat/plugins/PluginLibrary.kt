package dev.fishpi.mobile.compat.plugins

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.fishpi.mobile.plugin.*
import dev.fishpi.mobile.ui.plugins.library.LibraryPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

internal data class LibraryFile(val name: String, val code: String, val title: String)

internal enum class LibraryStatus(val label: String) {
    Running("运行中"),
    Waiting("已启用，待进入场景"),
    Disabled("未启用"),
    Loading("启动中"),
    Error("运行出错"),
    Stopped("已停止"),
    Broken("文件损坏"),
}

internal data class LibraryCall(val method: String, val durationMs: Long, val ok: Boolean, val error: String?)

internal data class LibraryEntry(
    val file: String,
    val title: String,
    val author: String,
    val version: String,
    val scenes: List<String>,
    val origin: String,
    val enabled: Boolean,
    val readable: Boolean,
    val status: LibraryStatus,
    val errors: List<String>,
    val calls: List<LibraryCall>,
    val lastEvent: Long,
    val permissionLabels: List<String>,
)

internal fun sceneLabel(scene: String): String = when (scene) {
    "article" -> "文章"
    "chatRoom" -> "聊天室"
    "privateChat" -> "私聊"
    "global" -> "全局"
    else -> scene
}

internal fun permissionLabel(raw: String): String = PluginCatalog.permissions[raw] ?: raw

internal class PluginLibrary(private val context: Context, private val handle: Long) {
    private val engine = PluginManager.get()

    suspend fun entries(): List<LibraryEntry> = withContext(Dispatchers.IO) {
        engine.pluginInfos(handle).sortedBy { it.name.lowercase() }.map { info ->
            val state = engine.runtimeState(handle, info.fileName)
            val origin = when (info.source) { PluginSource.Store -> "扩展集市"; PluginSource.Local -> "本地文件"; PluginSource.Unknown -> "未知来源" }
            val status = when {
                !info.readable -> LibraryStatus.Broken
                state.status == PluginStatus.Error -> LibraryStatus.Error
                state.status == PluginStatus.Loading -> LibraryStatus.Loading
                state.status == PluginStatus.Stopped -> LibraryStatus.Stopped
                state.status == PluginStatus.Running -> LibraryStatus.Running
                info.enabled -> LibraryStatus.Waiting
                else -> LibraryStatus.Disabled
            }
            LibraryEntry(
                file = info.fileName,
                title = info.name,
                author = info.author,
                version = info.version,
                scenes = info.scenes,
                origin = origin,
                enabled = info.enabled,
                readable = info.readable,
                status = status,
                errors = state.errors.toList(),
                calls = state.recentCalls.map { LibraryCall(it.method, it.durationMs, it.ok, it.error) },
                lastEvent = state.lastEventAt,
                permissionLabels = info.permissions.map(::permissionLabel),
            )
        }
    }

    suspend fun file(uri: Uri): LibraryFile = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "请选择设备上的插件文件" }
        val code = requireNotNull(context.contentResolver.openInputStream(uri)) { "文件无法打开" }.use { stream ->
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            while (true) {
                val size = stream.read(chunk)
                if (size < 0) break
                require(out.size() + size <= LIMIT) { "文件超过 2 MB" }; out.write(chunk, 0, size)
            }
            out.toString("UTF-8")
        }
        val header = requireNotNull(PluginHeaderParser.parse(code)) { "缺少有效的 FishPiPlugin 元信息" }
        header.checkCapabilities()
        val label = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        val stem = (label ?: header.name).replace(Regex("(?i)\\.js$"), "").replace(Regex("[^\\p{L}\\p{N}._-]"), "_").trim('.', '_', '-').take(90).ifEmpty { "plugin" }
        LibraryFile("$stem.js", code, header.name)
    }

    suspend fun install(name: String, code: String) = engine.importLocal(handle, name, code, PluginSource.Local)
    suspend fun source(name: String) = withContext(Dispatchers.IO) { engine.source(handle, name) }
    fun permissionsOf(code: String): List<String>? =
        PluginHeaderParser.parse(code)?.also { it.checkCapabilities() }?.permissions?.map(::permissionLabel)
    fun enable(name: String) = engine.enable(handle, name)
    fun disable(name: String) = engine.disable(handle, name)
    fun remove(name: String) = engine.uninstall(handle, name)
    fun preferences(name: String) = engine.settings(handle, name).mapValues { LibrarySetting.from(it.value) }.toSortedMap()
    fun put(name: String, key: String, draft: String, original: LibrarySetting?) =
        engine.setting(handle, name, key, LibrarySetting.encode(draft, original))
    fun forget(name: String, key: String) = engine.setting(handle, name, key, null)

    private companion object { const val LIMIT = 2 * 1024 * 1024 }
}

@Composable
internal fun PluginLibraryRoute(handle: Long, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    key(handle) { LibraryPage(remember(context, handle) { PluginLibrary(context, handle) }, onBack) }
}
