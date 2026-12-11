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
internal data class LibraryEntry(val file: String, val title: String, val author: String, val version: String, val scenes: List<String>, val origin: String, val enabled: Boolean, val readable: Boolean, val status: String, val errors: List<String>, val calls: List<String>, val lastEvent: Long)
internal class Consent(internal val grant: PluginGrant) {
    val file = grant.file
    val permissions = grant.permissions.map { PluginCatalog.permissions.getValue(it) }
}

internal class PluginLibrary(private val context: Context, private val handle: Long) {
    private val engine = PluginManager.get()

    suspend fun entries(): List<LibraryEntry> = withContext(Dispatchers.IO) {
        engine.pluginInfos(handle).sortedBy { it.name.lowercase() }.map { info ->
            val state = engine.runtimeState(handle, info.fileName)
            val origin = when (info.source) { PluginSource.Store -> "扩展集市"; PluginSource.Local -> "本地文件"; PluginSource.Unknown -> "未知来源" }
            val status = when (state.status) { PluginStatus.Error -> "运行出错"; PluginStatus.Disabled -> if (info.enabled) "已授权，等待进入适用场景" else "未启用"; PluginStatus.Loading -> "启动中"; PluginStatus.Stopped -> "已停止"; PluginStatus.Running -> "运行中" }
            LibraryEntry(info.fileName, info.name, info.author, info.version, info.scenes, origin, info.enabled, info.readable, if (info.readable) status else "文件损坏或缺少元信息", state.errors.toList(), state.recentCalls.map { "${it.method} · ${it.durationMs} ms · ${if (it.ok) "成功" else (it.error ?: "失败")}" }, state.lastEventAt)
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
        val label = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        val stem = (label ?: header.name).replace(Regex("(?i)\\.js$"), "").replace(Regex("[^\\p{L}\\p{N}._-]"), "_").trim('.', '_', '-').take(90).ifEmpty { "plugin" }
        LibraryFile("$stem.js", code, header.name)
    }

    suspend fun install(name: String, code: String) = engine.install(handle, name, code, PluginSource.Local)
    suspend fun source(name: String) = withContext(Dispatchers.IO) { engine.source(handle, name) }
    suspend fun consent(name: String): Consent = withContext(Dispatchers.IO) { Consent(engine.consent(handle, name)) }
    fun enable(granted: Consent) = engine.approve(granted.grant)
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
