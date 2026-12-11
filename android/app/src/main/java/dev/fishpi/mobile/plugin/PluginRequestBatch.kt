package dev.fishpi.mobile.plugin

import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONArray
import org.json.JSONObject
import java.io.StringReader

internal fun pluginRequestBatch(raw: String): JSONArray {
    return parsePluginValue(raw) as? JSONArray ?: error("插件请求格式无效")
}

internal fun parsePluginValue(raw: String): Any {
    require(raw.length <= 96 * 1024) { "插件调用超过大小限制" }
    var count = 0
    JsonReader(StringReader("[$raw]")).use { reader ->
        fun value(depth: Int): Any {
            require(depth <= 16 && ++count <= 2048) { "插件请求过于复杂" }
            return when (reader.peek()) {
                JsonToken.BEGIN_OBJECT -> JSONObject().apply {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        val key = reader.nextName()
                        require(key.length <= 128 && !has(key)) { "插件请求键名无效或重复" }
                        put(key, value(depth + 1))
                    }
                    reader.endObject()
                }
                JsonToken.BEGIN_ARRAY -> JSONArray().apply {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        require(length() < 128) { "插件请求列表过长" }; put(value(depth + 1))
                    }
                    reader.endArray()
                }
                JsonToken.STRING -> reader.nextString().also { require(it.length <= 32768) { "插件请求字段过长" } }
                JsonToken.NUMBER -> reader.nextString().let { n -> n.toIntOrNull() ?: n.toLongOrNull() ?: n.toDouble().also { require(it.isFinite()) } }
                JsonToken.BOOLEAN -> reader.nextBoolean()
                JsonToken.NULL -> { reader.nextNull(); JSONObject.NULL }
                else -> error("插件请求格式无效")
            }
        }
        reader.beginArray()
        val batch = value(0)
        reader.endArray()
        require(reader.peek() == JsonToken.END_DOCUMENT) { "插件请求格式无效" }
        return batch
    }
}
