package dev.fishpi.mobile.feature.extensionstore

import dev.fishpi.mobile.data.ExtensionStoreClient
import dev.fishpi.mobile.data.ExtensionStoreItem

internal enum class StoreFilter(val title: String, val type: String?) {
    All("全部", null),
    Plugins("插件", ExtensionStoreClient.TypeAppExtension),
    Themes("主题", ExtensionStoreClient.TypeAppTheme),
}

internal fun ExtensionStoreItem.displayName(): String = name.ifBlank { identifier }.ifBlank { "未命名扩展" }
