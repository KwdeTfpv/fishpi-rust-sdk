package dev.fishpi.mobile.compat.plugins

import dev.fishpi.mobile.plugin.parsePluginValue
import org.json.JSONArray
import org.json.JSONObject

internal enum class SettingKind(val label: String) {
    Text("文本"), Number("数字"), Array("数组"), Object("对象"), Flag("布尔值"), Null("空值"),
}

internal data class LibrarySetting(val raw: String, val display: String, val kind: SettingKind) {
    companion object {
        fun from(raw: String): LibrarySetting {
            val value = parsePluginValue(raw)
            val kind = when (value) {
                is Number -> SettingKind.Number
                is JSONArray -> SettingKind.Array
                is JSONObject -> SettingKind.Object
                is Boolean -> SettingKind.Flag
                JSONObject.NULL -> SettingKind.Null
                else -> SettingKind.Text
            }
            return LibrarySetting(raw, value as? String ?: raw, kind)
        }

        fun encode(draft: String, original: LibrarySetting?): String {
            if (original?.kind == SettingKind.Text) return JSONObject.quote(draft)
            val parsed = runCatching { from(draft) }.getOrNull()
            if (original == null) return parsed?.raw ?: JSONObject.quote(draft)
            require(parsed != null && parsed.kind == original.kind) { "请输入有效的${original.kind.label}" }
            return parsed.raw
        }
    }
}
