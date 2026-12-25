package dev.fishpi.mobile.apphost

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.fishpi.mobile.FishPiM3BridgedTheme
import dev.fishpi.mobile.FishPiThemeColorScheme
import dev.fishpi.mobile.FishPiThemePreset
import dev.fishpi.mobile.buildStoreThemeJson
import dev.fishpi.mobile.buildThemeOptions
import dev.fishpi.mobile.builtinThemeOptions
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.parseCustomFishPiTheme
import dev.fishpi.mobile.storeThemeKey
import dev.fishpi.mobile.previousKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal class AppearanceHost(private val context: Context, private val store: SessionStore) {
    private val assets = SkinAssets(context)
    private val fallback = FishPiThemePreset.Island.key
    private val builtins = builtinThemeOptions()
    private var imported by mutableStateOf(store.getImportedThemeJsons().mapNotNull { raw -> runCatching { parseCustomFishPiTheme(raw) }.getOrNull() })
    var options by mutableStateOf(buildThemeOptions(builtins, imported))
        private set
    private val appearance = context.getSharedPreferences("fishpi_ui_appearance_v2", Context.MODE_PRIVATE)
    private var skinKey by mutableStateOf(store.getThemePresetKey().let { saved ->
        options.firstOrNull { it.key == saved }?.key
            ?: imported.singleOrNull { it.previousKey() == saved }?.key?.also(store::saveThemePresetKey)
            ?: fallback
    })
    private var design by mutableStateOf(appearance.getBoolean("layout_design", true))
    val key: String get() = if (design) LayoutDesignKey else skinKey
    val designMode: Boolean get() = design
    val layouts = LayoutBindings(context)
    val roomImage: String? get() = wallpaper.ifBlank { if (design) "" else options.firstOrNull { it.key == skinKey }?.palette?.wallpaperImageUri.orEmpty() }.ifBlank { null }
    val appImage: String? get() = appWallpaper.ifBlank { null }
    var wallpaper by mutableStateOf(store.getChatWallpaperUri())
        private set
    var appWallpaper by mutableStateOf(store.getAppWallpaperUri())
        private set

    fun select(next: String) {
        if (options.none { it.key == next }) return
        skinKey = next
        design = false
        appearance.edit().putBoolean("layout_design", false).apply()
        store.saveThemePresetKey(next)
    }

    fun useDesign() {
        design = true
        appearance.edit().putBoolean("layout_design", true).apply()
    }

    fun changeWallpaper(uri: String) {
        val previous = wallpaper
        wallpaper = uri
        store.saveChatWallpaperUri(uri)
        if (previous != uri) removeLocalWallpaper(previous)
    }

    fun changeAppWallpaper(uri: String) {
        val previous = appWallpaper
        appWallpaper = uri
        store.saveAppWallpaperUri(uri)
        if (previous != uri) removeLocalWallpaper(previous)
    }

    private fun removeLocalWallpaper(uri: String) {
        if (uri.isBlank()) return
        val parsed = Uri.parse(uri)
        if (parsed.scheme != "file") return
        val path = parsed.path ?: return
        val directory = runCatching { File(context.filesDir, "wallpapers").canonicalFile }.getOrNull() ?: return
        val file = runCatching { File(path).canonicalFile }.getOrNull() ?: return
        if (file.parentFile == directory) file.delete()
    }

    fun saveEdited(raw: String): Result<String> = runCatching {
        val custom = parseCustomFishPiTheme(raw)
        replace(imported.filterNot { it.key == custom.key } + custom)
        custom.label
    }

    fun importAndApply(raw: String): Result<String> = runCatching {
        val custom = parseCustomFishPiTheme(raw)
        require(imported.none { it.key == custom.key }) { "皮肤标识已存在" }
        replace(imported + custom)
        select(custom.key)
        custom.label
    }

    suspend fun importPackage(uri: String, confirm: suspend (String) -> Boolean): Result<String?> {
        val staged = java.util.concurrent.atomic.AtomicReference<dev.fishpi.mobile.CustomFishPiTheme?>()
        return try {
            val custom = withContext(Dispatchers.IO) { assets.stage(uri).also(staged::set) }
            val previous = imported.firstOrNull { it.key == custom.key }
            if (previous != null && !confirm(previous.label)) return Result.success(null)
            check(imported.firstOrNull { it.key == custom.key } == previous) { "皮肤已发生变化，请重新导入" }
            replace(imported.filterNot { it.key == custom.key } + custom)
            select(custom.key)
            staged.set(null)
            Result.success(custom.label)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        } finally {
            staged.get()?.let { assets.release(it, imported, wallpaper) }
        }
    }

    fun installed(identifier: String, itemId: Long): Boolean = imported.any { it.key.removePrefix("custom:") == storeThemeKey(identifier, itemId) }

    fun saveFromMarket(identifier: String, itemId: Long, raw: String): Result<String> = runCatching {
        val custom = parseCustomFishPiTheme(buildStoreThemeJson(raw, identifier, itemId))
        replace(imported.filterNot { it.key == custom.key } + custom)
        if (!design && options.none { it.key == skinKey }) useDesign()
        custom.label
    }

    fun delete(id: String): Boolean {
        if (imported.none { it.key == id }) return false
        replace(imported.filterNot { it.key == id })
        if (skinKey == id) {
            skinKey = fallback
            store.saveThemePresetKey(fallback)
            if (!design) useDesign()
        }
        return true
    }

    private fun replace(next: List<dev.fishpi.mobile.CustomFishPiTheme>) {
        val replaced = imported.filter { previous -> next.none { it.rawJson == previous.rawJson } }
        store.saveImportedThemeJsons(next.map { it.rawJson })
        imported = next
        options = buildThemeOptions(builtins, next)
        replaced.forEach { assets.release(it, next, wallpaper) }
    }

    @Composable
    fun Provide(onDarkTheme: (Boolean) -> Unit, content: @Composable () -> Unit) {
        val active = options.firstOrNull { it.key == skinKey } ?: builtins.first { it.key == fallback }
        val designed = if (design) layoutDesign(layouts.layout, isSystemInDarkTheme()) else null
        val palette = designed?.palette ?: active.palette
        val baseTokens = designed?.tokens ?: active.tokens
        val tokens = baseTokens
        val image = wallpaper.ifBlank { if (design) "" else palette.wallpaperImageUri.orEmpty() }.ifBlank { null }
        SideEffect { onDarkTheme(tokens.colorScheme == FishPiThemeColorScheme.Dark) }
        FishPiM3BridgedTheme(
            palette = palette.copy(wallpaperImageUri = image),
            tokens = tokens,
            content = content,
        )
    }
}
