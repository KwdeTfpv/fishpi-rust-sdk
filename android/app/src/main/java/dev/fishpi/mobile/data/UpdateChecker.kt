package dev.fishpi.mobile.data

import android.content.Context
import dev.fishpi.mobile.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

internal data class ReleaseUpdateInfo(
    val versionCode: Int?,
    val versionName: String,
    val changelog: String,
    val channel: String,
    val urls: List<String> = emptyList(),
    val sha256: String = "",
    val sizeBytes: Long = 0L,
    val signedAsset: Boolean = false,
) {
    val tagName: String get() = "v$versionName"
    val isCurrent: Boolean get() = versionName == BuildConfig.VERSION_NAME && (versionCode == null || versionCode == BuildConfig.VERSION_CODE)
    val downgrade: Boolean get() = !isCurrent && !UpdateChecker.isNewer(this)
    val canInstall: Boolean get() = validDigest(sha256) && sizeBytes in 1L..MaxApkBytes && urls.isNotEmpty()
}

internal const val MaxApkBytes = 200L * 1024 * 1024
internal fun validDigest(value: String) = value.matches(Regex("[a-fA-F0-9]{64}"))

internal data class ReleaseUpdateCheckResult(val info: ReleaseUpdateInfo?, val message: String, val fresh: Boolean)

internal object UpdateChecker {
    private const val repository = "${BuildConfig.UPDATE_REPO_OWNER}/${BuildConfig.UPDATE_REPO_NAME}"
    private const val releases = "https://github.com/$repository/releases"
    private val versionPattern = Regex("""(\d+)\.(\d+)\.(\d+)(?:-rc\.(\d+))?""")
    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .callTimeout(7, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build()

    fun releasePage(info: ReleaseUpdateInfo) = "$releases/tag/${info.tagName}"

    private data class Manifest(val info: ReleaseUpdateInfo, val raw: String)
    private class Rejected : IOException()

    private fun parse(raw: String, verifier: UpdateVerification, channel: UpdateChannel): Manifest {
        val payload = verifier.payload(raw)
        require(payload.getString("repository").equals(repository, ignoreCase = true))
        require(payload.getString("channel") == channel.key)
        val version = payload.getString("versionName")
        require(matchesChannel(version, channel))
        val code = payload.getLong("versionCode")
        require(code in 1..Int.MAX_VALUE.toLong())
        val allowed = urls(version)
        val urls = payload.getJSONArray("urls")
        val sources = allowed.filter { source -> (0 until urls.length()).any { urls.optString(it) == source } }
        val info = ReleaseUpdateInfo(
            code.toInt(), version, payload.optString("changelog").trim(), channel.key,
            sources, payload.getString("sha256").lowercase(), payload.getLong("sizeBytes"),
        )
        require(info.canInstall)
        return Manifest(info, raw)
    }

    private fun cache(context: Context) = context.getSharedPreferences("signed-updates", Context.MODE_PRIVATE)

    private fun cached(context: Context, channel: UpdateChannel, verifier: UpdateVerification): Manifest? {
        val raw = cache(context).getString(channel.key, null) ?: return null
        return runCatching { parse(raw, verifier, channel) }.getOrNull()
    }

    private fun urls(version: String): List<String> {
        val official = "$releases/download/v$version/app-release.apk"
        return listOf(official, "https://gh-proxy.com/$official")
    }

    fun rememberTransfer(context: Context, info: ReleaseUpdateInfo?) {
        val data = info?.let {
            JSONObject().put("version", it.versionName).put("code", it.versionCode).put("notes", it.changelog)
                .put("channel", it.channel).put("sha", it.sha256).put("bytes", it.sizeBytes).put("urls", JSONArray(it.urls))
        }
        cache(context).edit().putString("transfer", data?.toString()).apply()
    }

    fun restore(context: Context): ReleaseUpdateInfo? {
        val data = JSONObject(cache(context).getString("transfer", null) ?: return null)
        val version = data.getString("version")
        val channel = UpdateChannel.entries.firstOrNull { it.key == data.getString("channel") } ?: return null
        if (!matchesChannel(version, channel)) return null
        val sources = data.getJSONArray("urls").toStringList().filter { it in urls(version) }
        return ReleaseUpdateInfo(data.optInt("code").takeIf { it > 0 }, version, data.getString("notes"), channel.key,
            sources, data.getString("sha"), data.getLong("bytes")).takeIf { it.canInstall && !it.isCurrent }
    }

    suspend fun checkForUpdate(context: Context, channel: UpdateChannel, manual: Boolean): ReleaseUpdateCheckResult {
        val verifier = UpdateVerification(context)
        val previous = cached(context, channel, verifier)
        val filename = "${channel.key}.json"
        val endpoints = listOf(
            "https://raw.githubusercontent.com/$repository/android-updates/$filename",
            "https://cdn.jsdelivr.net/gh/$repository@android-updates/$filename",
            "https://testingcf.jsdelivr.net/gh/$repository@android-updates/$filename",
        )
        var web: ReleaseUpdateInfo? = null
        var rejected = false
        val responses = mutableListOf<Manifest>()
        fun verified(raw: String): Manifest = try {
            parse(raw, verifier, channel)
        } catch (_: Exception) { throw Rejected() }
        coroutineScope {
            val results = Channel<Result<Manifest?>>(endpoints.size + 1)
            val jobs = (endpoints + "release").map { endpoint ->
                launch {
                    val result = try {
                        val source = if (endpoint == "release") {
                            val release = githubRelease(channel)
                            web = release
                            if (release.canInstall) {
                                results.trySend(Result.success(null))
                                return@launch
                            }
                            val signed = verified(request("$releases/download/${release.tagName}/signed-update.json"))
                            if (signed.info.tagName != release.tagName) throw Rejected()
                            signed
                        } else verified(request(endpoint))
                        Result.success(source)
                    } catch (error: CancellationException) { throw error }
                    catch (error: Exception) { Result.failure(error) }
                    results.trySend(result)
                }
            }
            val deadline = android.os.SystemClock.elapsedRealtime() + 9_000L
            var finish = deadline
            for (index in jobs.indices) {
                val remaining = finish - android.os.SystemClock.elapsedRealtime()
                val result = withTimeoutOrNull(remaining) { results.receive() } ?: break
                if (result.exceptionOrNull() is Rejected) rejected = true
                val manifest = result.getOrNull() ?: continue
                responses.add(manifest)
                if (isNewer(manifest.info) && (previous == null || compare(manifest.info, previous.info) >= 0)) {
                    finish = minOf(finish, android.os.SystemClock.elapsedRealtime() + 900L)
                }
            }
            jobs.forEach { it.cancel() }
        }
        val best = responses.maxWithOrNull { a, b -> compare(a.info, b.info) }
        val trusted = if (previous != null && (best == null || compare(previous.info, best.info) > 0)) previous else best
        if (trusted != null && trusted != previous) cache(context).edit().putString(channel.key, trusted.raw).apply()
        val info = trusted?.info
        val page = web
        val current = if (page != null && (info == null || compareVersions(page.versionName, info.versionName) > 0)) page else info
        if (current != null && !current.isCurrent && (manual || isNewer(current))) {
            val fresh = current.canInstall && (current === page || trusted == best)
            val message = when {
                !current.canInstall -> "${current.tagName} 暂无可验证的清单，可查看发布页"
                !fresh -> "未能刷新，显示上次已验证的 ${current.tagName}"
                current.downgrade -> "可回退到 ${current.tagName}"
                else -> "发现新版本 ${current.tagName}"
            }
            return ReleaseUpdateCheckResult(current, message, fresh)
        }
        if (current === page && page != null && page.canInstall) {
            return ReleaseUpdateCheckResult(null, "${channel.label}暂无更新：${page.tagName}", true)
        }
        if (best == null || trusted != best) {
            val message = when {
                rejected -> "更新清单验证失败，请确认应用签名或查看官方发布页"
                best != null -> "线路返回了过期版本，请稍后重试"
                page != null -> "发布页可用，但未取得已签名的${channel.label}清单"
                else -> "无法连接更新源，请切换网络或稍后重试"
            }
            throw IOException(message)
        }
        return ReleaseUpdateCheckResult(null, "${channel.label}暂无更新：${best.info.tagName}", true)
    }

    private suspend fun githubRelease(channel: UpdateChannel): ReleaseUpdateInfo {
        val api = "https://api.github.com/repos/$repository/releases"
        val releases = if (channel == UpdateChannel.Stable) JSONArray().put(JSONObject(request("$api/latest")))
            else JSONArray(request("$api?per_page=15"))
        for (index in 0 until releases.length()) {
            val item = releases.getJSONObject(index)
            if (item.optBoolean("draft")) continue
            val version = item.optString("tag_name").removePrefix("v")
            if (matchesChannel(version, channel)) {
                return releaseInfo(item, version, channel)
            }
        }
        throw IOException("未找到对应通道的版本")
    }

    internal data class History(val versions: List<ReleaseUpdateInfo>, val more: Boolean)

    suspend fun history(page: Int): History {
        val list = JSONArray(request("https://api.github.com/repos/$repository/releases?per_page=15&page=$page"))
        val versions = buildList {
            for (index in 0 until list.length()) {
                val item = list.getJSONObject(index)
                if (item.optBoolean("draft")) continue
                val version = item.optString("tag_name").removePrefix("v")
                val channel = UpdateChannel.entries.firstOrNull { matchesChannel(version, it) } ?: continue
                add(releaseInfo(item, version, channel))
            }
        }
        return History(versions, list.length() == 15)
    }

    suspend fun resolveHistory(context: Context, info: ReleaseUpdateInfo): ReleaseUpdateInfo {
        if (!info.signedAsset) return info
        val channel = UpdateChannel.fromKey(info.channel)
        val verifier = UpdateVerification(context)
        cached(context, channel, verifier)?.info?.takeIf { it.tagName == info.tagName }?.let { return it }
        val official = "$releases/download/${info.tagName}/signed-update.json"
        for (url in listOf(official, "https://gh-proxy.com/$official")) {
            try {
                val signed = parse(request(url), verifier, channel).info
                if (signed.tagName == info.tagName) return signed
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { continue }
        }
        return info
    }

    private fun releaseInfo(item: JSONObject, version: String, channel: UpdateChannel): ReleaseUpdateInfo {
        val info = ReleaseUpdateInfo(null, version, item.optString("body").trim(), channel.key)
        val assets = item.optJSONArray("assets") ?: return info
        val files = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
        if (files.any { it.optString("name") == "signed-update.json" }) return info.copy(signedAsset = true)
        val apk = files.singleOrNull { it.optString("name") == "app-release.apk" } ?: return info
        val digest = apk.optString("digest")
        if (!digest.startsWith("sha256:") || apk.optString("browser_download_url") != urls(version).first()) return info
        return info.copy(urls = urls(version), sha256 = digest.removePrefix("sha256:"), sizeBytes = apk.optLong("size"))
    }

    private suspend fun request(url: String): String = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(Request.Builder().url(url).header("User-Agent", "FishPi-Mobile-Android").build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWith(Result.failure(e))
            override fun onResponse(call: Call, response: Response) {
                continuation.resumeWith(runCatching {
                    response.use {
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        val source = it.body?.source() ?: throw IOException("响应为空")
                        if (source.request(512 * 1024L + 1)) throw IOException("清单过大")
                        source.readUtf8()
                    }
                })
            }
        })
    }

    private fun matchesChannel(name: String, channel: UpdateChannel) = versionPattern.matches(name) &&
        name.contains("-rc.") == (channel == UpdateChannel.Rc) && name.split('.', '-').all { it == "rc" || it.toIntOrNull() != null }

    fun isNewer(info: ReleaseUpdateInfo): Boolean {
        val order = compareVersions(info.versionName, BuildConfig.VERSION_NAME)
        return order > 0 || (order == 0 && (info.versionCode ?: 0) > BuildConfig.VERSION_CODE)
    }

    private fun compare(left: ReleaseUpdateInfo, right: ReleaseUpdateInfo): Int =
        compareVersions(left.versionName, right.versionName).takeIf { it != 0 } ?: compareValues(left.versionCode, right.versionCode)

    private fun compareVersions(left: String, right: String): Int {
        val a = versionPattern.matchEntire(left)?.groupValues ?: return 0
        val b = versionPattern.matchEntire(right)?.groupValues ?: return 0
        for (index in 1..4) {
            val order = (a[index].toLongOrNull() ?: Long.MAX_VALUE).compareTo(b[index].toLongOrNull() ?: Long.MAX_VALUE)
            if (order != 0) return order
        }
        return 0
    }
}
