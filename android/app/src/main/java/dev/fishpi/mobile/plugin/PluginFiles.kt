package dev.fishpi.mobile.plugin

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

internal data class PluginAccount(val handle: Long, val slotId: String)
internal data class PluginGrant(val owner: PluginAccount, val file: String, val revision: String, val permissions: List<String>)
internal data class PluginCode(val file: String, val script: String, val header: PluginHeader, val revision: String)

internal class PluginFiles(private val context: Context) {
    private val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "plugins")
    private val index = context.getSharedPreferences("plugin_v3_files", Context.MODE_PRIVATE)
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun file(name: String): File {
        require(name.matches(Regex("[\\p{L}\\p{N}._-]{1,100}\\.[jJ][sS]")) && !name.startsWith('.')) { "插件文件名无效" }
        return File(dir, name)
    }
    private fun revision(name: String, src: String) = "${index.getString("install:$name", "imported")}:${hash(src)}"
    private fun names() = dir.listFiles()?.filter { it.extension.equals("js", true) && Files.isRegularFile(it.toPath(), LinkOption.NOFOLLOW_LINKS) }?.map { it.name }?.sorted().orEmpty()
    private fun grants(owner: PluginAccount) = context.getSharedPreferences("plugin_v3_grants_${hash(owner.slotId)}", Context.MODE_PRIVATE)
    private fun values(owner: PluginAccount, name: String, revision: String): SharedPreferences = context.getSharedPreferences("plugin_v3_values_${hash("${owner.slotId}:$name:$revision")}", Context.MODE_PRIVATE)

    @Synchronized fun source(name: String): String {
        val f = file(name)
        require(Files.isRegularFile(f.toPath(), LinkOption.NOFOLLOW_LINKS) && f.length() <= LIMIT) { "插件文件不存在、过大或不可读取" }
        return Files.newInputStream(f.toPath(), LinkOption.NOFOLLOW_LINKS).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf); if (n < 0) break
                require(out.size() + n <= LIMIT) { "插件超过 2 MB" }; out.write(buf, 0, n)
            }
            out.toString("UTF-8")
        }
    }
    @Synchronized fun code(name: String): PluginCode {
        val src = source(name)
        val header = requireNotNull(PluginHeaderParser.parse(src)) { "缺少插件元信息" }
        return PluginCode(name, src, header, revision(name, src))
    }
    @Synchronized fun approved(owner: PluginAccount, scene: String): List<PluginCode> = grants(owner).all.keys.sorted().mapNotNull { name ->
        runCatching { code(name) }.getOrNull()?.takeIf { it.revision == grants(owner).getString(name, null) && it.header.supports(scene) }
    }
    @Synchronized fun stillGranted(owner: PluginAccount, name: String, revision: String) = grants(owner).getString(name, null) == revision
    @Synchronized fun approve(grant: PluginGrant) {
        val code = code(grant.file)
        require(code.revision == grant.revision && code.header.permissions == grant.permissions) { "文件已更改，请重新确认" }
        code.header.checkCapabilities()
        val prefs = grants(grant.owner)
        val stale = prefs.all.filter { (name, value) -> runCatching { code(name).revision }.getOrNull() != value }.keys
        val edit = prefs.edit()
        stale.forEach(edit::remove)
        require(prefs.contains(grant.file) || prefs.all.size - stale.size < 8) { "每个账号最多启用 8 个插件" }
        check(edit.putString(grant.file, grant.revision).commit()) { "授权未能保存" }
    }
    @Synchronized fun disable(owner: PluginAccount, name: String) {
        check(grants(owner).edit().remove(name).commit()) { "未能保存停用状态" }
    }
    @Synchronized fun install(owner: PluginAccount, name: String, script: String, source: PluginSource) {
        require(script.toByteArray().size <= LIMIT && PluginHeaderParser.parse(script) != null) { "文件超过 2 MB 或缺少插件元信息" }
        if (!dir.exists()) check(dir.mkdirs()) { "无法创建插件目录" }
        val target = file(name)
        require(target.exists() || names().size < 128) { "插件文件数量已达上限" }
        val tmp = File.createTempFile(".install-", ".tmp", dir)
        try {
            tmp.writeText(script)
            disable(owner, name)
            check(index.edit().putString("install:$name", UUID.randomUUID().toString()).putString("store:$name", if (source == PluginSource.Store) hash(script) else "").commit()) { "无法保存来源" }
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally { tmp.delete() }
    }
    @Synchronized fun uninstall(owner: PluginAccount, name: String) {
        disable(owner, name)
        check(file(name).delete()) { "无法删除插件文件" }
        index.edit().putString("install:$name", UUID.randomUUID().toString()).remove("store:$name").apply()
    }
    @Synchronized fun infos(owner: PluginAccount?): List<PluginInfo> = names().map { name -> runCatching {
        val c = code(name); val h = c.header
        val source = when (index.getString("store:$name", null)) {
            null -> PluginSource.Unknown; "" -> PluginSource.Local; c.revision.substringAfter(':') -> PluginSource.Store; else -> PluginSource.Unknown
        }
        PluginInfo(h.name, h.version, h.author, h.scenes, name, owner != null && stillGranted(owner, name, c.revision), source)
    }.getOrElse { PluginInfo(name, "", "", emptyList(), name, false, readable = false) } }
    fun settings(owner: PluginAccount, name: String, revision: String): Map<String, String> = values(owner, name, revision).all.mapValues { it.value.toString() }
    @Synchronized fun set(owner: PluginAccount, name: String, revision: String, key: String, value: String?) {
        require(key.isNotBlank() && key.length <= 128) { "存储键无效" }
        val prefs = values(owner, name, revision)
        if (value == null) { prefs.edit().remove(key).apply(); return }
        val all = prefs.all
        require(value.length <= 8192 && (key in all || all.size < 64) && all.entries.sumOf { if (it.key == key) 0 else it.value.toString().length } + value.length <= 65536) { "插件存储额度不足" }
        parsePluginValue(value)
        prefs.edit().putString(key, value).apply()
    }
    private companion object { const val LIMIT = 2 * 1024 * 1024 }
}
