package dev.fishpi.mobile.compat.skins

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.fishpi.mobile.CustomFishPiTheme
import dev.fishpi.mobile.FishPiThemeColorScheme
import dev.fishpi.mobile.FishPiThemeOption
import dev.fishpi.mobile.FishPiThemeTokens
import dev.fishpi.mobile.buildEditableThemeJson
import dev.fishpi.mobile.parseCustomFishPiTheme
import dev.fishpi.mobile.utils.ThemeTokenColorSections
import dev.fishpi.mobile.utils.ThemeTokenMetricSections
import org.json.JSONObject
import java.util.UUID

internal data class SkinField(val section: String, val label: String, val group: String, val key: String, val alias: String, val range: ClosedFloatingPointRange<Float>? = null) {
    fun error(input: String): String? = if (range == null) {
        if (input.trim().matches(Regex("#[0-9a-fA-F]{6}"))) null else "请输入 #RRGGBB"
    } else {
        if (input.trim().toFloatOrNull()?.let { it.isFinite() && it in range } == true) null else "请输入 ${range.start} 至 ${range.endInclusive} 的数值"
    }
}

internal val skinFields: List<SkinField> = buildList {
    ThemeTokenColorSections.forEach { section -> section.colors.forEach { spec ->
        val key = spec.label.substringBefore(' ')
        add(SkinField(section.label, spec.label, "colors", key, spec.key.name.replaceFirstChar { it.lowercase() }))
    } }
    val paths = listOf(Triple("radius", "radius-selector", "selector"), Triple("radius", "radius-field", "field"), Triple("radius", "radius-box", "box"), Triple("radius", "radius-shell", "shell"),
        Triple("spacing", "page", "page"), Triple("spacing", "section", "section"), Triple("spacing", "item", "item"), Triple("spacing", "control", "control"),
        Triple("border", "border", "width"), Triple("border", "opacity", "opacity"), Triple("depth", "depth", "level"))
    ThemeTokenMetricSections.flatMap { section -> section.metrics.map { section.label to it } }.zip(paths).forEach { (entry, path) ->
        add(SkinField(entry.first, entry.second.label, path.first, path.second, path.third, entry.second.range))
    }
}

private fun Color.visualHex(): String = if ((toArgb() ushr 24) == 255) "#%06X".format(toArgb() and 0xffffff) else "#%08X".format(toArgb())

internal fun visualJson(name: String, description: String, tokens: FishPiThemeTokens): JSONObject {
    val result = JSONObject(buildEditableThemeJson(name, description, tokens))
    val colors = with(tokens.colors) { listOf(base100, base200, base300, baseContent, primary, primaryContent, secondary, secondaryContent, accent, accentContent, neutral, neutralContent, info, success, warning, error, messageOutgoing) }
    skinFields.filter { it.group == "colors" }.zip(colors).forEach { (spec, color) -> result.getJSONObject("colors").put(spec.key, color.visualHex()) }
    return result
}

internal class SkinDraft(val option: FishPiThemeOption, val newSkin: Boolean) {
    val original = visualJson(option.label, option.description, option.tokens)
    val initialName = if (newSkin) "${option.label} 副本" else option.label
    val id = "skin-${UUID.randomUUID()}"
    fun initial(field: SkinField): String = original.getJSONObject(field.group).getStringValue(field.key)
    fun render(name: String, description: String, scheme: FishPiThemeColorScheme, changes: Map<SkinField,String>): CustomFishPiTheme {
        require(name.isNotBlank()) { "请输入皮肤名称" }
        val raw = option.rawJson
        val root = JSONObject(raw ?: original.toString())
        if (newSkin || raw == null) root.put("key", id)
        if (name != option.label || newSkin) root.put(if (root.has("label") && root.optString("name").isBlank()) "label" else "name", name.trim())
        if (description != option.description) root.put("description", description)
        if (scheme != option.tokens.colorScheme) root.put(if (root.has("prefersdark") && root.optString("colorScheme").isBlank()) "prefersdark" else "colorScheme", scheme.name.lowercase())
        changes.forEach { (field, value) ->
            require(field.error(value) == null) { "${field.label}：${field.error(value)}" }
            val obj = root.optJSONObject(field.group) ?: JSONObject().also { root.put(field.group, it) }
            val effectiveAlias = if (field.range == null) obj.optString(field.alias).isNotBlank() else obj.has(field.alias)
            obj.put(if (effectiveAlias) field.alias else field.key, if (field.range == null) value.trim() else value.trim().toDouble())
        }
        val updating = !newSkin && raw != null
        if (updating && root.optString("key").isBlank() && root.optString("id").isBlank()) {
            val stable = option.key.removePrefix("custom:")
            root.put("key", stable.ifBlank { id })
        }
        val parsed = parseCustomFishPiTheme(root.toString())
        if (updating) require(parsed.key == option.key && option.key.removePrefix("custom:").isNotBlank()) { "不能保留原皮肤身份，请返回皮肤库另存副本" }
        if (newSkin) require(parsed.key != option.key) { "副本不能覆盖原皮肤" }
        require(parsed.previewImageUris == option.previewImageUris && parsed.palette.wallpaperImageUri == option.palette.wallpaperImageUri) { "原皮肤的壁纸或预览资源未能往返" }
        val after = visualJson(parsed.label, parsed.description, parsed.tokens)
        require(parsed.tokens.colorScheme == scheme && parsed.label == (if (name != option.label || newSkin) name.trim() else option.label)) { "主题信息未能往返" }
        val derivedChanged = scheme != option.tokens.colorScheme || changes.keys.any { it.group == "colors" && (it.key == "primary" || it.key == "base-200") }
        skinFields.forEach { field ->
            if (derivedChanged && field.key == "message-outgoing" && field !in changes && raw != null && root.optJSONObject("colors")?.let { it.optString(field.alias).ifBlank { it.optString(field.key) }.isBlank() } != false) return@forEach
            val expected = changes[field]?.trim() ?: initial(field)
            val actual = after.getJSONObject(field.group).getStringValue(field.key)
            require(if (field.range == null) expected.equals(actual, ignoreCase = true) else expected.toFloat() == actual.toFloat()) { "${field.label} 未能往返" }
        }
        return parsed
    }
}

private fun JSONObject.getStringValue(key: String): String = get(key).toString()

internal fun importVisualJson(text: String): String {
    val source = JSONObject(text)
    require(source.optJSONObject("colors") != null) { "缺少颜色对象" }
    skinFields.forEach { field ->
        val group = source.optJSONObject(field.group) ?: return@forEach
        val key = if (field.range == null) {
            if (group.optString(field.alias).isNotBlank()) field.alias else field.key
        } else if (group.has(field.alias)) field.alias else field.key
        if (group.has(key)) {
            val value = group.get(key).toString()
            if (field.range == null && value.isBlank()) return@forEach
            val valid = if (field.range == null) runCatching { android.graphics.Color.parseColor(value.trim()) }.isSuccess else field.error(value) == null
            require(valid) { "${field.label} 格式不正确" }
        }
    }
    val parsed = parseCustomFishPiTheme(text)
    return visualJson(parsed.label, parsed.description, parsed.tokens).put("key", "skin-${UUID.randomUUID()}").toString()
}
