package dev.fishpi.mobile.plugin

import dev.fishpi.mobile.data.extensionStoreAccessToken
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

internal object PluginV3Request {
    private const val baseUrl = "https://fishpi.cn"
    private const val maxBody = 1_048_576
    private const val maxResponse = 2_097_152

    fun execute(handle: Long, args: JSONObject): JSONObject {
        args.only("path", "method", "body", "idempotencyKey", "timeoutMs")
        val path = args.getString("path").trim()
        require(path.length <= 2048 && path.startsWith("/api/v3/") && !path.contains('\\') && !path.contains('#') && !path.contains('\n') && !path.contains('\r') && !path.contains("//") && !path.contains("/../") && !path.endsWith("/..") && !path.contains("/./") && !path.endsWith("/.")) { "接口路径无效" }
        val method = args.optString("method", "GET").trim().uppercase().ifBlank { "GET" }
        require(method in setOf("GET", "POST", "PUT", "PATCH", "DELETE")) { "请求方法无效" }
        val body = when {
            args.isNull("body") -> null
            args.opt("body") is JSONObject || args.opt("body") is JSONArray -> args.get("body").toString()
            args.opt("body") is String -> args.getString("body")
            else -> throw IllegalArgumentException("请求内容无效")
        }?.also { require(it.toByteArray(Charsets.UTF_8).size <= maxBody) { "请求内容过大" } }
        val key = if (method == "GET") null else {
            val supplied = args.optString("idempotencyKey").trim()
            if (supplied.isBlank()) UUID.randomUUID().toString() else {
                require(supplied.matches(Regex("[A-Za-z0-9._:-]{1,128}"))) { "幂等键无效" }
                supplied
            }
        }
        val timeout = args.optInt("timeoutMs", 30_000).coerceIn(1_000, 120_000)
        val token = extensionStoreAccessToken(handle)
        val connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = timeout
            readTimeout = timeout
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("User-Agent", "FishPi-Mobile-Android")
            if (body != null && method != "GET") {
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            if (key != null) setRequestProperty("Idempotency-Key", key)
            if (body != null && method != "GET") {
                doOutput = true
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val buffer = CharArray(8192)
                val builder = StringBuilder()
                while (builder.length < maxResponse) {
                    val read = reader.read(buffer)
                    if (read <= 0) break
                    builder.append(buffer, 0, minOf(read, maxResponse - builder.length))
                }
                builder.toString()
            }.orEmpty()
            return JSONObject().put("ok", status in 200..299).put("status", status).put("body", text)
        } finally {
            connection.disconnect()
        }
    }
}
