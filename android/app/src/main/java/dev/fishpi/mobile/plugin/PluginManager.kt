package dev.fishpi.mobile.plugin

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.data.AppearancePurchaseJournal
import dev.fishpi.mobile.data.AppearanceRepository
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.data.MemberProfiles
import dev.fishpi.mobile.data.StreamConversation
import dev.fishpi.mobile.realtime.ChatRoomEvent
import dev.fishpi.mobile.realtime.RealtimeConnectionManager
import dev.fishpi.mobile.data.PurchaseOutcome
import dev.fishpi.mobile.data.TransferJournal
import dev.fishpi.mobile.data.TransferOrder
import dev.fishpi.mobile.data.account.AccountRepository
import dev.fishpi.mobile.domain.appearance.AppearanceQuote
import dev.fishpi.mobile.feature.pluginui.PluginUiController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

data class PluginInfo(val name: String, val version: String, val author: String, val scenes: List<String>, val fileName: String, val enabled: Boolean, val source: PluginSource = PluginSource.Unknown, val readable: Boolean = true, val permissions: List<String> = emptyList())
enum class PluginSource { Store, Local, Unknown }
data class PluginToolbarAction(val pluginId: String, val entryId: String, val id: String, val label: String, val subtitle: String = "", val icon: String = "", val enabled: Boolean = true)
data class PluginToolbarEntry(val pluginId: String, val id: String, val title: String, val icon: String = "", val actions: List<PluginToolbarAction>)
data class PluginMenuAction(val pluginId: String, val id: String, val scene: String, val label: String, val enabled: Boolean = true)
enum class PluginStatus { Disabled, Loading, Running, Error, Stopped }
data class CallRecord(val method: String, val durationMs: Long, val ok: Boolean, val error: String?)
data class PluginRuntimeState(val status: PluginStatus = PluginStatus.Disabled, val lastEventAt: Long = 0, val errors: List<String> = emptyList(), val recentCalls: List<CallRecord> = emptyList())

class PluginManager private constructor(private val context: Context) {
    companion object {
        @Volatile private var instance: PluginManager? = null
        fun init(ctx: Context): PluginManager = instance ?: synchronized(this) {
            instance ?: PluginManager(ctx.applicationContext).also { instance = it }
        }
        fun get() = checkNotNull(instance) { "插件管理器尚未初始化" }
    }
    class SceneToken internal constructor(internal val owner: PluginAccount) {
        internal var released = false
        internal var systemMessage: ((String) -> Unit)? = null
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val files = PluginFiles(context)
    private val runtime by lazy {
        listOf("plugin-runtime.js", "plugin-sdk.js").joinToString("\n") { name ->
            context.assets.open(name).bufferedReader().use { it.readText() }
        }
    }
    private val docs = PluginUiController.get()
    @Volatile private var account: PluginAccount? = null
    private val stack = linkedMapOf<SceneToken, String>()
    private var current: SceneToken? = null
    private var foreground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    private var generation = 0L
    private var loader: Job? = null
    private var chatEventsJob: Job? = null
    private var privateEventsJob: Job? = null
    private var privateRows: Map<String, String>? = null
    private val active = mutableMapOf<String, PluginSandbox>()
    private val states = ConcurrentHashMap<String, PluginRuntimeState>()
    private val engine = PluginEngine(context)
    var toolbarEntries by mutableStateOf(emptyList<PluginToolbarEntry>()); private set
    var menuActions by mutableStateOf(emptyList<PluginMenuAction>()); private set
    private val scene get() = stack[current].orEmpty()
    private fun sceneOrNull(): String? = current?.let { stack[it] }

    init {
        docs.setActionHandler { id, action, fields ->
            val sb = active[id]?.takeIf(::visible) ?: error("插件已停止")
            sb.emit("uiAction", JSONObject().put("actionId", action).put("nodeId", fields.optString("nodeId")).put("values", fields.optJSONObject("values")))
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> { foreground = true; reload() }
                Lifecycle.Event.ON_STOP -> { foreground = false; reload() }
                else -> Unit
            }
        })
    }
    fun bindAccount(handle: Long, slotId: String) {
        require(handle > 0 && slotId.isNotBlank())
        if (account == PluginAccount(handle, slotId)) return
        account?.let { unbindAccount(it.handle) }; account = PluginAccount(handle, slotId)
        bindRealtime(handle)
        reload()
    }
    fun unbindAccount(handle: Long) {
        if (account?.handle != handle) return
        chatEventsJob?.cancel(); chatEventsJob = null
        privateEventsJob?.cancel(); privateEventsJob = null
        privateRows = null
        account = null
        stack.keys.forEach { it.released = true; it.systemMessage = null }
        stack.clear(); current = null; reload(); states.clear()
    }
    private fun bindRealtime(handle: Long) {
        chatEventsJob?.cancel(); privateEventsJob?.cancel()
        privateRows = null
        chatEventsJob = scope.launch {
            RealtimeConnectionManager.chatEvents(handle).collect { event -> broadcastChatEvent(event) }
        }
        privateEventsJob = scope.launch {
            RealtimeConnectionManager.conversationsState(handle).collect { state ->
                val rows = state.snapshot?.rows ?: return@collect
                val previous = privateRows
                privateRows = rows.associate { it.peerId to it.lastId }
                if (previous == null) return@collect
                val lastSeen = previous.values.maxOfOrNull { decimalKey(it) }
                for (row in rows) {
                    if (!row.available || !row.messageAvailable || row.fromMe) continue
                    val old = previous[row.peerId]
                    val newer = if (old != null) decimalKey(row.lastId) > decimalKey(old)
                        else lastSeen == null || decimalKey(row.lastId) > lastSeen
                    if (newer) broadcastPrivateMessage(row)
                }
            }
        }
    }
    private fun decimalKey(id: String) = id.padStart(20, '0')
    internal fun bound(handle: Long) = checkNotNull(account?.takeIf { it.handle == handle }) { "插件账号已切换或退出" }
    fun acquireSceneToken(handle: Long) = SceneToken(bound(handle))
    fun setSceneFor(token: SceneToken, scene: String) {
        if (token.released || account !== token.owner) return
        require(scene in PluginHeader.SCENE_NAMES)
        val previous = stack.remove(token)
        stack[token] = scene
        if (current === token && previous != scene) reload() else setTop()
    }
    fun releaseSceneToken(token: SceneToken) {
        token.released = true; token.systemMessage = null; stack.remove(token); setTop()
    }
    private fun setTop() {
        val top = stack.keys.lastOrNull()
        if (top !== current) { current = top; reload() }
    }
    fun setSystemMessageHandler(token: SceneToken, handler: ((String) -> Unit)?) {
        if (!token.released && token.owner === account) token.systemMessage = handler
    }
    private fun stop(name: String) {
        active.remove(name)?.destroy(); docs.retirePlugin(name)
        cancelStreams(name)
        toolbarEntries = toolbarEntries.filterNot { it.pluginId == name }; menuActions = menuActions.filterNot { it.pluginId == name }
    }
    private fun reload() {
        val stamp = ++generation
        loader?.cancel()
        val owner = account
        if (!foreground || owner == null) {
            stopAll()
            engine.close()
            return
        }
        val inScene = sceneOrNull()
        loader = scope.launch {
            val codes = withContext(Dispatchers.IO) { files.approved(owner, inScene) }
            if (stamp != generation || account !== owner) return@launch
            val desired = codes.associateBy { it.file }
            active.keys.toList().forEach { name ->
                val running = active[name]
                val next = desired[name]
                if (next == null || running == null || running.revision != next.revision || running.header != next.header) {
                    stop(name)
                    states[name] = if (next == null) PluginRuntimeState(status = PluginStatus.Stopped) else getState(name).copy(status = PluginStatus.Stopped)
                }
            }
            if (desired.isEmpty()) { engine.close(); return@launch }
            val runtime = try { withContext(Dispatchers.IO) { runtime } } catch (error: java.io.IOException) {
                if (stamp == generation) codes.forEach { code -> if (active[code.file] == null) states[code.file] = PluginRuntimeState(status = PluginStatus.Error, errors = listOf("无法载入插件引擎资源")) }
                return@launch
            }
            if (stamp != generation || account !== owner) return@launch
            codes.forEach { code ->
                if (stamp != generation || account !== owner) return@launch
                if (active[code.file] != null) return@forEach
                if (!files.stillGranted(owner, code.file, code.revision)) return@forEach
                val sb = PluginSandbox(code.file, code.header, owner, code.revision, this@PluginManager)
                states[code.file] = getState(code.file).copy(status = PluginStatus.Loading)
                active[code.file] = sb; sb.start(engine, runtime, code.script)
            }
        }
    }
    private fun stopAll() {
        active.keys.toList().forEach { name -> stop(name); states[name] = PluginRuntimeState(status = PluginStatus.Stopped) }
    }
    internal fun started(sb: PluginSandbox) { if (visible(sb)) states[sb.fileName] = getState(sb.fileName).copy(status = PluginStatus.Running) }
    internal fun failed(sb: PluginSandbox, reason: String) {
        if (active[sb.fileName] !== sb) return
        val state = getState(sb.fileName)
        stop(sb.fileName); states[sb.fileName] = state.copy(status = PluginStatus.Error, lastEventAt = System.currentTimeMillis(), errors = (state.errors + reason).takeLast(16))
    }
    internal fun visible(sb: PluginSandbox) = foreground && account === sb.owner && current?.released != true && active[sb.fileName] === sb && sb.header.supports(sceneOrNull()) && files.stillGranted(sb.owner, sb.fileName, sb.revision)
    private fun front(token: SceneToken) = foreground && current === token && account === token.owner && !token.released
    private fun getState(name: String) = states[name] ?: PluginRuntimeState()
    internal fun runtimeState(handle: Long, name: String): PluginRuntimeState {
        val owner = bound(handle)
        val snapshot = getState(name)
        check(account === owner) { "插件账号已切换或退出" }
        return snapshot
    }
    fun emitToolbarAction(token: SceneToken, pluginId: String, entryId: String, actionId: String, context: JSONObject? = null) {
        if (!front(token) || toolbarEntries.none { it.pluginId == pluginId && it.id == entryId && it.actions.any { a -> a.id == actionId && a.enabled } }) return
        val sb = active[pluginId]?.takeIf(::visible) ?: return
        val data = JSONObject().put("entryId", entryId).put("actionId", actionId)
        if (context != null && scene == "article") {
            data.put("context", JSONObject().apply { for (k in listOf("id", "title", "author", "markdown")) put(k, context.optString(k).take(if (k == "markdown") 32768 else 256)) })
        }
        sb.emit("toolbarAction", data)
    }
    private fun publicMessage(message: JSONObject): JSONObject? {
        val id = message.optString("oId")
        if (!id.matches(Regex("[0-9]{1,32}")) || message.optBoolean("revoked") || message.optString("contentKind") != "markdown") return null
        return JSONObject().apply { for (k in listOf("oId", "userName", "userNickname", "content", "contentKind", "time")) put(k, message.optString(k).take(if (k == "content") 8192 else 128)) }
    }
    private fun broadcast(event: String, data: JSONObject) {
        active.values.toList().filter(::visible).forEach { it.emit(event, data) }
    }
    private fun messageJson(message: ChatRoomMessage) = JSONObject().apply {
        put("oId", message.oId)
        put("userName", message.userName.take(128))
        put("userNickname", message.userNickname.take(128))
        put("userAvatarURL", message.userAvatarURL.take(512))
        put("content", message.content.take(8192))
        put("contentKind", message.contentKind.wire)
        put("time", message.time)
        put("authorId", message.authorId.take(64))
        message.redPacket?.let { packet ->
            put("redPacket", JSONObject().apply {
                put("type", packet.type); put("typeName", packet.typeName); put("money", packet.money)
                put("count", packet.count); put("got", packet.got); put("message", packet.message.take(200))
                put("finished", packet.finished)
            })
        }
    }
    private fun broadcastChatEvent(event: ChatRoomEvent) {
        broadcast("chatEvent", when (event) {
            is ChatRoomEvent.Message -> JSONObject().put("type", "message").put("message", messageJson(event.message))
            is ChatRoomEvent.Revoke -> JSONObject().put("type", "revoke").put("messageId", event.messageId)
            is ChatRoomEvent.Reaction -> JSONObject().apply {
                put("type", "reaction")
                put("messageId", event.update.messageId)
                put("actorReaction", event.update.actorReaction.take(64))
                put("actorUserId", event.update.actorUserId.take(64))
                put("unavailable", event.unavailable)
                put("reactions", JSONArray().apply {
                    event.update.summary.forEach { item ->
                        put(JSONObject().apply {
                            put("value", item.value.take(64)); put("emoji", item.emoji.take(64))
                            put("count", item.count); put("selected", item.selected)
                        })
                    }
                })
            }
            is ChatRoomEvent.RedPacketStatus -> JSONObject().apply {
                put("type", "redPacket"); put("id", event.id); put("messageId", event.update.messageId)
                put("count", event.update.count); put("got", event.update.got); put("whoGive", event.update.whoGive.take(128))
                put("actor", event.actor.take(128)); put("actorId", event.actorId.take(64)); put("createdAt", event.createdAt)
            }
            is ChatRoomEvent.Barrage -> JSONObject().put("type", "barrage").put("message", messageJson(event.message))
            is ChatRoomEvent.Presence -> JSONObject().apply {
                put("type", "presence"); put("id", event.id); put("text", event.text.take(200))
                put("username", event.username.take(128)); put("avatarUrl", event.avatarUrl?.take(512).orEmpty())
                put("joined", event.joined); put("createdAt", event.createdAt)
                put("mountId", event.mountId.orEmpty()); put("mountVersion", event.mountVersion ?: 0L)
            }
            is ChatRoomEvent.DiscussChanged -> JSONObject().put("type", "discuss").put("topic", event.topic.take(2000)).put("revision", event.revision)
        })
        if (event is ChatRoomEvent.Message && event.created && !event.message.unavailable) {
            broadcast("chatMessage", messageJson(event.message))
        }
    }
    private fun broadcastPrivateMessage(row: StreamConversation) {
        if (!row.available || !row.messageAvailable || row.fromMe) return
        broadcast("privateMessage", JSONObject().apply {
            put("peerId", row.peerId)
            put("userName", row.userName.take(128))
            put("nickname", row.nickname.take(128))
            put("avatar", row.avatar.take(512))
            put("messageId", row.lastId)
            put("preview", row.preview.take(2048))
            put("sentAt", row.sentAt)
            put("unread", row.unread)
        })
    }
    fun emitMenuAction(token: SceneToken, pluginId: String, actionId: String, scene: String, message: JSONObject) {
        if (!front(token) || this.scene != "chatRoom" || scene != this.scene || menuActions.none { it.pluginId == pluginId && it.id == actionId && it.enabled }) return
        val sb = active[pluginId]?.takeIf(::visible) ?: return
        val data = publicMessage(message) ?: return
        sb.emit("menuAction", JSONObject().put("scene", scene).put("actionId", actionId).put("message", data))
    }
    internal suspend fun dispatch(sb: PluginSandbox, method: String, a: JSONObject): JSONObject {
        if (!visible(sb)) return problem("插件已停用")
        val id = sb.fileName
        val start = SystemClock.elapsedRealtime()
        val result = try {
            val capability = PluginCatalog.capability(method)
            when {
                capability == null -> problem("此版本未开放该插件调用：${method.take(80)}")
                capability.route == "profession" -> {
                    withContext(Dispatchers.IO) { professionRead(sb.owner.handle, method, a) }
                }
                capability.route != "host" -> {
                    val payload = sb.clientConfig?.let { config ->
                        if (method == "sendChatRoomMessage") JSONObject(a.toString()).put("client", config.first).put("version", config.second) else a
                    } ?: a
                    withContext(Dispatchers.IO) { capabilityRead(sb.owner.handle, method, payload) }
                }
                else -> {
                    when (method) {
                    "storage.get" -> { a.only("key"); ok().put("value", files.settings(sb.owner, id, sb.revision)[a.getString("key")] ?: JSONObject.NULL) }
                    "storage.set" -> { a.only("key", "value"); files.set(sb.owner, id, sb.revision, a.getString("key"), a.getString("value")); ok() }
                    "storage.remove" -> { a.only("key"); files.set(sb.owner, id, sb.revision, a.getString("key"), null); ok() }
                    "systemMessage" -> { a.only("text"); checkNotNull(current?.systemMessage) { "当前没有聊天室" }("[插件 $id] ${a.getString("text").take(512)}"); ok() }
                    "app.notify" -> { a.only("text", "message", "title", "type", "durationMs"); FishPiNotifier.show("[插件 $id] " + listOf(a.optString("title"), a.optString("text", a.optString("message"))).filter(String::isNotBlank).joinToString("：").take(512)); ok() }
                    "toolbar.register" -> registerToolbar(id, a)
                    "toolbar.clear", "toolbar.unregister" -> { toolbarEntries = toolbarEntries.filterNot { it.pluginId == id && (method == "toolbar.clear" || it.id == a.optString("id")) }; ok() }
                    "menu.register" -> {
                        val target = a.optString("scene", "chatRoom")
                        check(target == "chatRoom") { "公开消息菜单仅支持聊天室" }
                        if (!sb.header.isGlobal()) check(scene == "chatRoom") { "公开消息菜单仅支持进入聊天室后注册" }
                        val item = PluginMenuAction(id, a.label("id"), target, a.label("label"), a.optBoolean("enabled", true))
                        val rest = menuActions.filterNot { it.pluginId == id && it.id == item.id }
                        menuActions = rest + item
                        ok()
                    }
                    "menu.clear", "menu.unregister" -> { menuActions = menuActions.filterNot { it.pluginId == id && (method == "menu.clear" || it.id == a.optString("id")) }; ok() }
                    "ui.open" -> docs.open(id, a)
                    "ui.update" -> docs.update(id, a); "ui.clear" -> docs.clear(id); "ui.close" -> docs.close(id)
                    "ui.streamPush" -> docs.streamPush(id, a); "ui.streamEnd" -> docs.streamEnd(id, a)
                    "ui.copy" -> { a.only("text"); copyText(a.getString("text").take(8192)) }
                    "ui.exportCard" -> exportCard(a)
                    "chat.setClientType" -> { a.only("client", "version"); sb.clientConfig = setClientType(a); ok() }
                    "chat.clearClientType" -> { sb.clientConfig = null; ok() }
                    "http.request" -> httpRequest(sb, a)
                    "v3.request" -> withContext(Dispatchers.IO) { PluginV3Request.execute(sb.owner.handle, a) }
                    "http.stream.start" -> httpStreamStart(sb, a)
                    "http.stream.abort" -> { a.only("streamId"); abortStream(sb, a.getString("streamId").trim()); ok() }
                    "transferPoint" -> withContext(Dispatchers.IO) { transferPoint(sb, a) }
                    "purchaseAppearanceItem" -> withContext(Dispatchers.IO) { purchaseAppearance(sb, a) }
                    else -> problem("此版本未开放该插件调用：${method.take(80)}")
                }
                }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { problem(e.message?.take(200) ?: "插件请求无效") }
        if (!visible(sb)) return problem("插件已停用")
        val state = getState(id)
        val record = CallRecord(method.take(80), SystemClock.elapsedRealtime() - start, result.optBoolean("ok"), result.optString("error").takeIf { it.isNotBlank() })
        states[id] = state.copy(recentCalls = (state.recentCalls + record).takeLast(12), lastEventAt = System.currentTimeMillis())
        return result
    }
    private class ActiveStream(val owner: String, val call: okhttp3.Call)
    private val activeStreams = ConcurrentHashMap<String, ActiveStream>()
    private val streamClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    private fun setClientType(a: JSONObject): Pair<String, String> {
        val client = a.getString("client").trim()
        val version = a.getString("version").trim()
        require(client.length in 1..32 && version.length in 1..32) { "客户端标识无效" }
        return client to version
    }

    private fun abortStream(sb: PluginSandbox, streamId: String) {
        val stream = activeStreams[streamId]?.takeIf { it.owner == sb.fileName } ?: return
        if (activeStreams.remove(streamId, stream)) stream.call.cancel()
    }

    private fun cancelStreams(owner: String) {
        activeStreams.entries.filter { it.value.owner == owner }.forEach { entry ->
            if (activeStreams.remove(entry.key, entry.value)) entry.value.call.cancel()
        }
    }

    private fun releaseStream(streamId: String, call: okhttp3.Call) {
        val stream = activeStreams[streamId] ?: return
        if (stream.call === call) activeStreams.remove(streamId, stream)
    }

    private fun copyText(text: String): JSONObject {
        FishPiNotifier.success("已复制")
        scope.launch(Dispatchers.Main.immediate) {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.setPrimaryClip(android.content.ClipData.newPlainText("FishPi", text))
        }
        return ok()
    }

    private fun exportCard(a: JSONObject): JSONObject {
        a.only("title", "author", "avatar", "source", "markdown", "footer")
        val markdown = a.getString("markdown").take(200_000)
        require(markdown.isNotBlank()) { "卡片内容为空" }
        PluginCardExporter.export(
            appContext = context,
            title = a.optString("title"),
            author = a.optString("author"),
            avatarUrl = a.optString("avatar"),
            source = a.optString("source").ifBlank { "摸鱼派 · 插件卡片" },
            markdown = markdown,
            footer = a.optString("footer"),
        )
        return ok()
    }

    private suspend fun httpRequest(sb: PluginSandbox, a: JSONObject): JSONObject {
        a.only("url", "method", "headers", "body", "timeoutMs")
        val url = a.getString("url").trim()
        require(url.startsWith("https://") || url.startsWith("http://")) { "地址无效" }
        val method = a.optString("method", "GET").trim().uppercase().ifBlank { "GET" }
        require(method in setOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD")) { "请求方法无效" }
        val headers = a.optJSONObject("headers") ?: JSONObject()
        require(headers.length() <= 16) { "请求头过多" }
        val body = if (a.isNull("body")) null else a.optString("body").take(1_048_576)
        val timeout = a.optInt("timeoutMs", 30_000).coerceIn(1_000, 120_000)
        return withContext(Dispatchers.IO) {
            val connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = timeout
                readTimeout = timeout
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("User-Agent", "FishPi-Mobile-Android")
                headers.keys().forEach { key ->
                    if (key.length in 1..64) setRequestProperty(key, headers.optString(key).take(1024))
                }
                if (body != null && method != "GET" && method != "HEAD") {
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
                    while (builder.length < 2_097_152) {
                        val read = reader.read(buffer)
                        if (read <= 0) break
                        builder.append(buffer, 0, read)
                    }
                    builder.toString()
                }.orEmpty()
                JSONObject().put("ok", status in 200..299).put("status", status).put("body", text)
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun httpStreamStart(sb: PluginSandbox, a: JSONObject): JSONObject {
        a.only("streamId", "url", "method", "headers", "body", "timeoutMs")
        val streamId = a.getString("streamId").trim()
        require(streamId.matches(Regex("[A-Za-z0-9._-]{1,64}"))) { "流标识无效" }
        val url = a.getString("url").trim()
        require(url.startsWith("https://") || url.startsWith("http://")) { "地址无效" }
        val method = a.optString("method", "POST").trim().uppercase().ifBlank { "POST" }
        val headers = a.optJSONObject("headers") ?: JSONObject()
        val text = if (a.isNull("body")) null else a.optString("body").take(1_048_576)
        val timeout = a.optInt("timeoutMs", 120_000).coerceIn(1_000, 600_000)
        val request = okhttp3.Request.Builder()
            .url(url)
            .header("Accept", "text/event-stream")
            .header("User-Agent", "FishPi-Mobile-Android")
            .apply { headers.keys().forEach { key -> if (key.length in 1..64) header(key, headers.optString(key).take(1024)) } }
            .method(method, if (text != null && method != "GET" && method != "HEAD") text.toRequestBody("application/json".toMediaTypeOrNull()) else null)
            .build()
        val call = streamClient.newBuilder().callTimeout(timeout.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS).build().newCall(request)
        val stream = ActiveStream(sb.fileName, call)
        if (activeStreams.putIfAbsent(streamId, stream) != null) return problem("流标识已占用")
        call.enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, error: java.io.IOException) {
                releaseStream(streamId, call)
                if (call.isCanceled()) return
                emitStream(sb, JSONObject().put("streamId", streamId).put("type", "error").put("error", error.message ?: "网络错误"))
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                response.use { reply ->
                    if (!reply.isSuccessful) {
                        releaseStream(streamId, call)
                        emitStream(sb, JSONObject().put("streamId", streamId).put("type", "error").put("error", "HTTP ${reply.code}"))
                        return
                    }
                    val source = reply.body?.source()
                    if (source == null) {
                        releaseStream(streamId, call)
                        emitStream(sb, JSONObject().put("streamId", streamId).put("type", "error").put("error", "响应为空"))
                        return
                    }
                    try {
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.substring(5).trim()
                            if (data == "[DONE]") break
                            if (data.isNotEmpty()) emitStream(sb, JSONObject().put("streamId", streamId).put("type", "chunk").put("data", data.take(65_536)))
                        }
                        releaseStream(streamId, call)
                        emitStream(sb, JSONObject().put("streamId", streamId).put("type", "done"))
                    } catch (error: Exception) {
                        releaseStream(streamId, call)
                        if (!call.isCanceled()) emitStream(sb, JSONObject().put("streamId", streamId).put("type", "error").put("error", error.message ?: "读取失败"))
                    }
                }
            }
        })
        return ok()
    }

    private fun emitStream(sb: PluginSandbox, payload: JSONObject) {
        scope.launch(kotlinx.coroutines.Dispatchers.Main.immediate) {
            if (visible(sb)) sb.emit("httpStream", payload)
        }
    }

    private fun sessionFor(sb: PluginSandbox): AppSession? {
        val current = AccountRepository.get(context).accounts.value.current ?: return null
        return current.takeIf { it.handle == sb.owner.handle && it.slotId == sb.owner.slotId }
    }

    private suspend fun transferPoint(sb: PluginSandbox, a: JSONObject): JSONObject {
        a.only("username", "userName", "amount", "points", "memo")
        val session = sessionFor(sb) ?: return problem("插件账号已切换")
        val name = a.optString("username", a.optString("userName")).trim()
        require(name.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "收款人无效" }
        val amount = a.optLong("amount", a.optLong("points"))
        require(amount >= 2) { "金额至少 2" }
        val memo = if (a.isNull("memo")) null else a.optString("memo").take(128)
        val identity = MemberProfiles(session.handle).identity(name)
        require(identity.name != session.user.userName) { "不能给自己转账" }
        val receipt = TransferJournal(context.applicationContext, session).send(TransferOrder(identity.name, identity.id, amount, memo), false)
        return ok().put("id", receipt.id).put("recipient", receipt.recipient).put("amount", receipt.amount)
            .put("received", receipt.received).put("fee", receipt.fee).put("memo", receipt.memo)
    }

    private suspend fun purchaseAppearance(sb: PluginSandbox, a: JSONObject): JSONObject {
        a.only("productId", "itemId", "id", "days", "termDays")
        val session = sessionFor(sb) ?: return problem("插件账号已切换")
        val id = listOf("productId", "itemId", "id").firstOrNull { a.has(it) && !a.isNull(it) }?.let(a::optString)?.trim().orEmpty()
        require(id.isNotEmpty()) { "商品无效" }
        val days = a.optInt("days", a.optInt("termDays", 30))
        require(days == 7 || days == 30) { "租期无效" }
        val repository = AppearanceRepository(session.handle, AppearancePurchaseJournal(context.applicationContext, session.user.userId))
        val item = repository.catalog().firstOrNull { it.id == id } ?: return problem("商品不存在或未上架")
        val quote = item.quotes.firstOrNull { it.days == days } ?: return problem("该商品不支持所选租期")
        return when (val outcome = repository.purchase(quote, null)) {
            is PurchaseOutcome.Confirmed -> ok().put("outcome", "confirmed").put("id", outcome.receipt.id)
                .put("itemId", id).put("days", days).put("points", outcome.receipt.paidPoints).put("expiresAt", outcome.receipt.expiresAt)
            is PurchaseOutcome.Declined -> problem(outcome.message)
            is PurchaseOutcome.Review -> ok().put("outcome", "review").put("itemId", id).put("days", days).put("message", outcome.message)
        }
    }

    private fun ok() = JSONObject().put("ok", true)
    private fun JSONObject.label(key: String) = getString(key).trim().also { require(it.length in 1..80) { "无效的插件入口名称" } }
    private fun registerToolbar(id: String, a: JSONObject): JSONObject {
        val entry = a.label("id"); val actions = a.getJSONArray("actions"); require(actions.length() >= 1) { "工具操作数量无效" }
        val list = (0 until actions.length()).map { i -> actions.getJSONObject(i).let { PluginToolbarAction(id, entry, it.label("id"), it.label("label"), it.optString("subtitle").take(100), it.optString("icon").take(200), it.optBoolean("enabled", true)) } }
        require(list.distinctBy { it.id }.size == list.size) { "工具操作 ID 重复" }
        val rest = toolbarEntries.filterNot { it.pluginId == id && it.id == entry }
        toolbarEntries = rest + PluginToolbarEntry(id, entry, a.label("title"), a.optString("icon").take(200), list); return ok()
    }
    internal fun pluginInfos(handle: Long): List<PluginInfo> = files.infos(bound(handle))
    internal fun enable(handle: Long, name: String) {
        val owner = bound(handle)
        val code = files.code(name)
        code.header.checkCapabilities()
        files.approve(PluginGrant(owner, name, code.revision, code.header.permissions))
        reload()
    }
    internal fun disable(handle: Long, name: String) { val owner = bound(handle); files.disable(owner, name); stop(name); states[name] = getState(name).copy(status = PluginStatus.Disabled) }
    internal fun uninstall(handle: Long, name: String) { files.uninstall(bound(handle), name); stop(name); states.remove(name) }
    internal fun source(handle: Long, name: String) = bound(handle).let { files.source(name) }
    internal fun settings(handle: Long, name: String) = files.settings(bound(handle), name, files.code(name).revision)
    internal fun setting(handle: Long, name: String, key: String, value: String?) = files.set(bound(handle), name, files.code(name).revision, key, value)
    internal suspend fun install(handle: Long, name: String, script: String, source: PluginSource) = withContext(Dispatchers.Main.immediate) {
        val owner = bound(handle); stop(name)
        files.install(owner, name, script, source)
        val code = files.code(name)
        code.header.checkCapabilities()
        files.approve(PluginGrant(owner, name, code.revision, code.header.permissions))
        states[name] = PluginRuntimeState()
        reload()
    }
    internal suspend fun importLocal(handle: Long, name: String, script: String, source: PluginSource) = withContext(Dispatchers.Main.immediate) {
        val owner = bound(handle); stop(name)
        requireNotNull(PluginHeaderParser.parse(script)) { "缺少有效的 FishPiPlugin 元信息" }.checkCapabilities()
        files.install(owner, name, script, source)
        states[name] = PluginRuntimeState()
        reload()
    }
    internal suspend fun installStore(handle: Long, name: String, code: String) = install(handle, storePluginFileName(name), code, PluginSource.Store)
    fun storePluginFileName(preferredName: String): String {
        val stem = preferredName.removeSuffix(".js").replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_', '.', '-').take(90).ifBlank { "store-plugin" }; return "$stem.js"
    }
    internal fun storePluginInfo(handle: Long, preferredName: String) = pluginInfos(handle).firstOrNull { it.fileName == storePluginFileName(preferredName) }
    internal fun storePluginMatchesSource(handle: Long, preferredName: String, source: String) = runCatching { this.source(handle, storePluginFileName(preferredName)) == source }.getOrDefault(false)
}
