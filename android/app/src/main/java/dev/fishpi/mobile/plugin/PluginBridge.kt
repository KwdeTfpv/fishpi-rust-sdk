package dev.fishpi.mobile.plugin

import dev.fishpi.mobile.data.PluginCapabilitiesNative
import org.json.JSONObject

internal const val PLUGIN_READ = "plugin.read"

internal data class PluginCapability(val method: String, val permission: String, val route: String)

internal object PluginCatalog {
    private val document: JSONObject by lazy {
        JSONObject(PluginCapabilitiesNative.catalog()).optJSONObject("data") ?: JSONObject()
    }

    val permissions: Map<String, String> by lazy {
        val out = LinkedHashMap<String, String>()
        document.optJSONArray("permissions")?.let { array ->
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                out[item.getString("id")] = item.getString("description")
            }
        }
        out
    }

    val capabilities: Map<String, PluginCapability> by lazy {
        val out = LinkedHashMap<String, PluginCapability>()
        document.optJSONArray("capabilities")?.let { array ->
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val method = item.getString("method")
                out[method] = PluginCapability(method, item.optString("permission"), item.getString("route"))
            }
        }
        out
    }

    fun capability(method: String): PluginCapability? = capabilities[method]
}

internal fun problem(message: String, code: String = "capability_denied") =
    JSONObject().put("ok", false).put("code", code).put("error", message)

internal fun JSONObject.only(vararg allowed: String) {
    require(keys().asSequence().all { it in allowed }) { "请求包含未授权的参数" }
}

internal fun professionRead(handle: Long, method: String, args: JSONObject): JSONObject {
    fun number(key: String, default: Int, max: Int): Int {
        if (!args.has(key)) return default
        val value = args.opt(key)
        require(value is Int && value in 1..max) { "职业分页参数无效" }
        return value
    }
    fun id(): String = (args.opt("id") as? String)?.takeIf { it.matches(Regex("[0-9]{1,19}")) }
        ?: error("职业 ID 无效")
    val page = number("page", 1, Int.MAX_VALUE)
    val size = number("size", 20, 50)
    val raw = when (method) {
        "profession.progress" -> { args.only("page", "size"); PluginCapabilitiesNative.progress(handle, page, size) }
        "profession.levels" -> { args.only("id"); PluginCapabilitiesNative.levels(handle, id()) }
        "profession.records" -> { args.only("id", "page", "size"); PluginCapabilitiesNative.records(handle, id(), page, size) }
        "profession.ranking" -> { args.only("id", "page", "size"); PluginCapabilitiesNative.ranking(handle, id(), page, size) }
        else -> return problem("插件不支持此调用")
    }
    val envelope = JSONObject(raw)
    if (envelope.optBoolean("ok")) return envelope
    val error = envelope.optJSONObject("error") ?: return problem("职业读取失败", "protocol")
    return problem(error.optString("message", "职业读取失败"), error.optString("code", error.optString("kind", "api"))).apply {
        for (key in listOf("status", "retryAfter")) if (error.has(key)) put(key, error.get(key))
    }
}

internal fun capabilityRead(handle: Long, method: String, args: JSONObject): JSONObject {
    val envelope = runCatching { JSONObject(PluginCapabilitiesNative.call(handle, method, args.toString())) }
        .getOrElse { return problem("插件请求未能完成", "protocol") }
    if (envelope.optBoolean("ok")) {
        val data = envelope.opt("data")
        return JSONObject().put("ok", true).put("data", data ?: JSONObject.NULL)
    }
    val error = envelope.optJSONObject("error") ?: return problem("插件请求失败", "protocol")
    return problem(error.optString("message", "插件请求失败"), error.optString("code", error.optString("kind", "api"))).apply {
        for (key in listOf("status", "retryAfter")) if (error.has(key)) put(key, error.get(key))
    }
}
