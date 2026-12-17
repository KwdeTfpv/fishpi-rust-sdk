package dev.fishpi.mobile.plugin

internal data class PluginHeader(
    val name: String, val author: String, val version: String,
    val scenes: List<String>, val permissions: List<String>,
) {
    fun checkCapabilities() {
        require(scenes.all { it in SUPPORTED_SCENES }) { "版本不兼容：仅支持文章、聊天室、私聊或全局场景" }
    }
    fun isGlobal() = "global" in scenes
    fun supports(scene: String?): Boolean {
        if (isGlobal()) return true
        if (scene == null || scene !in SCENE_NAMES) return false
        return scenes.isEmpty() || scene in scenes
    }
    companion object {
        val SCENE_NAMES = setOf("article", "chatRoom", "privateChat")
        val SUPPORTED_SCENES = SCENE_NAMES + "global"
    }
}

internal object PluginHeaderParser {
    private val meta = Regex("""^//\s*@(\w+)\s+(.+)$""", RegexOption.MULTILINE)
    fun parse(script: String): PluginHeader? {
        val start = script.indexOf("==FishPiPlugin==")
        val end = script.indexOf("==/FishPiPlugin==")
        if (start < 0 || end <= start || end - start > 4096) return null
        val fields = meta.findAll(script.substring(start, end)).associate { it.groupValues[1] to it.groupValues[2].trim() }
        fun list(key: String) = fields[key]?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)?.distinct().orEmpty()
        val name = fields["name"]?.takeIf { it.isNotBlank() && it.length <= 80 } ?: return null
        return PluginHeader(name, fields["author"].orEmpty(), fields["version"].orEmpty(), list("scenes"), list("permissions"))
    }
}
