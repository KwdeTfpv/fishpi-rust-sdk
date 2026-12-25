package dev.fishpi.mobile.feature.extensionstore

import dev.fishpi.mobile.data.ExtensionStoreClient
import dev.fishpi.mobile.data.ExtensionStoreUploadRequest
import dev.fishpi.mobile.plugin.PluginHeaderParser
import org.json.JSONObject

internal const val StoreTheme = ExtensionStoreClient.TypeAppTheme
internal const val StorePlugin = ExtensionStoreClient.TypeAppExtension

internal fun ExtensionStoreUploadRequest.validationIssue(upgradeInput: String): String = when {
    name.isBlank() -> "请填写名称"
    !Regex("[A-Za-z0-9_.-]{3,100}").matches(identifier) -> "标识应为 3–100 位字母、数字、点、连字符或下划线"
    price.toIntOrNull()?.let { it >= 0 } != true -> "请填写非负整数标价"
    language.isBlank() -> "请填写源码语言"
    upgradeInput.isNotBlank() && (upgradeFromId == null || upgradeFromId <= 0) -> "升级来源必须是正整数项目 ID"
    !isDraft && code.isBlank() -> "请填写源码"
    !isDraft && type == StoreTheme && runCatching { JSONObject(code) }.isFailure -> "主题源码必须是有效 JSON 对象"
    !isDraft && type == StorePlugin && PluginHeaderParser.parse(code) == null -> "未能读取 FishPiPlugin 元信息"
    else -> ""
}
