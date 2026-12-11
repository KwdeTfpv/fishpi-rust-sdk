package dev.fishpi.mobile.apphost

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.graphics.BitmapFactory
import android.util.Xml
import dev.fishpi.mobile.utils.uriDisplayName
import java.util.zip.ZipFile
import dev.fishpi.mobile.CustomFishPiTheme
import dev.fishpi.mobile.importFishPiThemePackage
import dev.fishpi.mobile.parseCustomFishPiTheme
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal class SkinAssets(private val context: Context) {
    private val packages = File(context.filesDir, "skin-assets-v1").canonicalFile
    private val legacy = File(context.filesDir, "themes").canonicalFile

    fun stage(uri: String): CustomFishPiTheme {
        val stage = File(context.cacheDir, "skin-stage-${UUID.randomUUID()}").canonicalFile
        check(stage.mkdir()) { "无法创建主题导入目录" }
        val isolated = object : ContextWrapper(context) { override fun getFilesDir(): File = stage }
        var installed: File? = null
        try {
            val source = Uri.parse(uri)
            require(context.uriDisplayName(source)?.endsWith(".fpt", ignoreCase = true) == true) { "请选择 FishPi 主题包（.fpt）" }
            val archive = File(stage, "source.fpt")
            context.contentResolver.openInputStream(source).use { stream ->
                requireNotNull(stream) { "无法读取主题包" }
                archive.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var written = 0L
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        written += count
                        require(written <= 128L * 1024 * 1024) { "主题包超过 128 MiB" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            val manifest = ZipFile(archive).use { zip ->
                require(zip.size() <= 1024) { "主题包文件过多" }
                var total = 0L
                zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
                    require(entry.size in 0L..64L * 1024 * 1024) { "主题资源大小无效" }
                    total += entry.size
                    require(total <= 256L * 1024 * 1024) { "主题包解压后过大" }
                }
                val entry = requireNotNull(zip.getEntry("theme.json")) { "主题包缺少 theme.json" }
                require(entry.size in 1L..2L * 1024 * 1024) { "主题描述大小无效" }
                zip.getInputStream(entry).bufferedReader().use { JSONObject(it.readText()) }
            }
            val identity = parseCustomFishPiTheme(manifest.toString()).key.removePrefix("custom:")
            val root = File(stage, "themes").canonicalFile
            require(File(root, identity).canonicalFile.parentFile == root) { "主题包标识无效" }
            val imported = importFishPiThemePackage(isolated, Uri.fromFile(archive).toString())
            val raw = JSONObject(imported.rawJson)
            val staged = File(stage, "themes").canonicalFile
            val candidate = staged.listFiles()?.singleOrNull { it.isDirectory }?.canonicalFile
            require(candidate != null && candidate.parentFile == staged && candidate.name.isNotBlank()) { "主题包标识无效" }
            require(packages.isDirectory || packages.mkdirs()) { "无法保存主题包" }
            val folder = File(packages, UUID.randomUUID().toString())
            check(candidate.renameTo(folder)) { "无法保存主题资源" }
            installed = folder
            fun relocate(value: String): String {
                if (value.isBlank()) return value
                val parsed = Uri.parse(value)
                if (parsed.scheme in listOf("https", "http")) { require(!parsed.host.isNullOrBlank()) { "图片地址无效" }; return value }
                val src = local(value)
                if (src == null || !src.toPath().startsWith(candidate.toPath())) {
                    require(parsed.scheme == "content" || (src != null && knownAsset(src))) { "主题包引用了不可迁移的本地资源" }
                    context.contentResolver.openInputStream(parsed).use { require(it != null && it.read() >= 0) { "主题资源不可读" } }
                    return value
                }
                val next = File(folder, src.relativeTo(candidate).path)
                require(next.isFile && validImage(next)) { "主题包图片不可读：${next.name}" }
                return Uri.fromFile(next).toString()
            }
            raw.optJSONObject("wallpaper")?.let { if (it.has("image")) it.put("image", relocate(it.getString("image"))) }
            val declared = manifest.optJSONObject("previews") ?: JSONObject()
            val resolved = raw.optJSONObject("previews")
            listOf("chat", "chatroom", "home", "article", "profile").forEach { slot ->
                val value = resolved?.optString(slot).orEmpty().ifBlank { declared.optString(slot) }
                if (value.isNotBlank()) declared.put(slot, relocate(value))
            }
            if (declared.length() > 0) raw.put("previews", declared)
            if (folder.listFiles().isNullOrEmpty()) { check(folder.delete()); installed = null }
            if (raw.optString("key").isBlank() && raw.optString("id").isBlank()) raw.put("key", candidate.name)
            return parseCustomFishPiTheme(raw.toString()).also { require(it.key.removePrefix("custom:").isNotBlank()) { "主题包标识无效" } }
        } catch (failure: Throwable) {
            installed?.takeIf { it.canonicalFile.parentFile == packages }?.deleteRecursively()
            throw failure
        } finally {
            if (stage.parentFile == context.cacheDir.canonicalFile) stage.deleteRecursively()
        }
    }

    fun release(removed: CustomFishPiTheme, kept: List<CustomFishPiTheme>, wallpaper: String) {
        val live = kept.flatMap(::resources).mapNotNull(::local) + listOfNotNull(local(wallpaper))
        val roots = resources(removed).mapNotNull(::local).mapNotNull { file ->
            generateSequence(file.parentFile) { it.parentFile }.firstOrNull { it.parentFile == packages || it.parentFile == legacy }
        }.distinct()
        for (folder in roots) if ((folder.parentFile == packages || folder.parentFile == legacy) && live.none { it.toPath().startsWith(folder.toPath()) }) folder.deleteRecursively()
    }

    private fun validImage(file: File): Boolean {
        if (file.extension.equals("svg", ignoreCase = true)) return runCatching {
            file.inputStream().use { stream -> Xml.newPullParser().run { setInput(stream, null); nextTag(); name == "svg" } }
        }.getOrDefault(false)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    private fun knownAsset(file: File) = file.isFile && (file.toPath().startsWith(legacy.toPath()) || file.toPath().startsWith(packages.toPath()))

    private fun resources(theme: CustomFishPiTheme) = theme.previewImageUris.values + listOfNotNull(theme.palette.wallpaperImageUri)
    private fun local(value: String): File? = runCatching { Uri.parse(value).takeIf { it.scheme == "file" }?.path?.let { File(it).canonicalFile } }.getOrNull()
}
