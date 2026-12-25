package dev.fishpi.mobile.feature.extensionstore

import dev.fishpi.mobile.data.ExtensionStoreClient
import dev.fishpi.mobile.data.ExtensionStoreItem
import dev.fishpi.mobile.plugin.PluginHeaderParser
import dev.fishpi.mobile.plugin.PluginManager
import dev.fishpi.mobile.storeThemeKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val ExtensionStoreItem.isTheme get() = type == ExtensionStoreClient.TypeAppTheme
internal val ExtensionStoreItem.themeKey get() = "custom:${storeThemeKey(identifier, id)}"
private val ExtensionStoreItem.storeName get() = identifier.ifBlank { name }.ifBlank { "store-plugin-$id" }

internal data class StoreInstallation(
    val installed: Boolean,
    val version: String? = null,
    val updatable: Boolean = false,
    val matchesSource: Boolean = false,
)

internal class StoreInstaller(
    private val owner: Long,
    private val client: ExtensionStoreClient,
    private val saveTheme: (String, Long, String) -> Result<String>,
    private val themeInstalled: (String, Long) -> Boolean,
) {
    suspend fun inspect(items: List<ExtensionStoreItem>, detail: StoreDetail?): Map<Long, StoreInstallation> {
        val themes = items.filter { it.isTheme }.associate { it.id to StoreInstallation(themeInstalled(it.identifier, it.id)) }
        val plugins = items.filterNot { it.isTheme }
        if (plugins.isEmpty()) return themes
        return themes + withContext(Dispatchers.IO) {
            val manager = PluginManager.get()
            val local = manager.pluginInfos(owner).associateBy { it.fileName }
            plugins.associate { item ->
                val info = local[manager.storePluginFileName(item.storeName)]
                val source = detail?.takeIf { it.selected == item.id }?.source.orEmpty()
                item.id to StoreInstallation(
                    installed = info != null,
                    version = info?.version,
                    updatable = info != null && storeIsNewer(item.version, info.version),
                    matchesSource = info != null && source.isNotBlank() && manager.storePluginMatchesSource(owner, item.storeName, source),
                )
            }
        }
    }

    suspend fun download(item: ExtensionStoreItem): String = withContext(Dispatchers.IO) {
        client.downloadItemContent(item).also { require(it.isNotBlank()) { "下载内容为空" } }
    }

    suspend fun install(item: ExtensionStoreItem, code: String): String = when (item.type) {
        ExtensionStoreClient.TypeAppTheme -> {
            saveTheme(item.identifier, item.id, code).getOrThrow()
            "已加入皮肤库，尚未应用"
        }
        ExtensionStoreClient.TypeAppExtension -> {
            requireNotNull(PluginHeaderParser.parse(code)) { "未能读取 FishPiPlugin 元信息" }.checkCapabilities()
            PluginManager.get().installStore(owner, item.storeName, code)
            "已安装并启用"
        }
        else -> error("不支持的集市项目类型")
    }
}

private fun versionParts(value: String): List<Int>? {
    val digits = Regex("\\d+")
        .findAll(value.trim().removePrefix("v").removePrefix("V"))
        .map { it.value.toIntOrNull() ?: 0 }
        .toList()
    return digits.ifEmpty { null }
}

private fun storeIsNewer(store: String, installed: String): Boolean {
    val target = versionParts(store) ?: return false
    val local = versionParts(installed) ?: return false
    for (index in 0 until maxOf(target.size, local.size)) {
        val left = target.getOrElse(index) { 0 }
        val right = local.getOrElse(index) { 0 }
        if (left != right) return left > right
    }
    return false
}
