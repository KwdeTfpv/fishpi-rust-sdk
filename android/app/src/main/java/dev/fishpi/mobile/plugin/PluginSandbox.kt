package dev.fishpi.mobile.plugin

import android.content.Context
import android.os.SystemClock
import androidx.javascriptengine.IsolateStartupParameters
import androidx.javascriptengine.JavaScriptIsolate
import androidx.javascriptengine.JavaScriptSandbox
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val direct = Executor { it.run() }

internal suspend fun <T> ListenableFuture<T>.awaitPlugin(): T = suspendCancellableCoroutine { continuation ->
    addListener({
        if (continuation.isActive) {
            try { continuation.resume(get()) }
            catch (error: Exception) { continuation.resumeWithException(error) }
        }
    }, direct)
}

internal class PluginEngine(private val context: Context) {
    private var pending: ListenableFuture<JavaScriptSandbox>? = null
    private var sandbox: JavaScriptSandbox? = null
    private var closing: CompletableDeferred<Unit>? = null

    suspend fun isolate(): JavaScriptIsolate {
        closing?.await()
        check(JavaScriptSandbox.isSupported()) { "系统 WebView 不支持安全的 JavaScript 沙箱" }
        val future = pending ?: JavaScriptSandbox.createConnectedInstanceAsync(context).also { pending = it }
        val service = future.awaitPlugin()
        check(pending === future) { "插件引擎已关闭" }
        sandbox = service
        require(service.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE) &&
            service.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_TERMINATION)) { "请更新系统 WebView 以支持限额和隔离终止" }
        return service.createIsolate(IsolateStartupParameters().apply { setMaxHeapSizeBytes(16L * 1024 * 1024) })
    }

    fun close() {
        val old = pending
        pending = null
        val live = sandbox
        sandbox = null
        if (live != null) {
            live.close()
        } else if (old != null) {
            val gate = CompletableDeferred<Unit>()
            closing = gate
            old.addListener({
                val service = runCatching { old.get() }.getOrNull()
                try { service?.close() } finally { gate.complete(Unit) }
            }, direct)
        }
    }
}

internal class PluginSandbox(
    val fileName: String,
    val header: PluginHeader,
    val owner: PluginAccount,
    val revision: String,
    private val manager: PluginManager,
) {
    private data class Event(val name: String, val data: JSONObject, val whenSent: Long)
    private val events = Channel<Event>(32)
    private val job = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Main.immediate + job)
    private var isolate: JavaScriptIsolate? = null
    private var lastWindow = 0L
    private var calls = 0
    private var openedBy = 0L
    private var modalTicket = false
    @Volatile internal var destroyed = false
    internal var clientConfig: Pair<String, String>? = null

    fun consumeModalTicket(): Boolean {
        if (!modalTicket || SystemClock.elapsedRealtime() - openedBy > 5000) return false
        modalTicket = false
        return true
    }

    fun start(engine: PluginEngine, runtime: String, script: String) {
        scope.launch {
            try {
                val js = withTimeout(10_000) { engine.isolate() }
                isolate = js
                evaluate(js, "$runtime\n;(function(){\n$script\n})();\n''")
                pump(js)
                manager.started(this@PluginSandbox)
                for (event in events) {
                    if (!manager.visible(this@PluginSandbox)) continue
                    openedBy = event.whenSent
                    modalTicket = event.name in setOf("toolbarAction", "menuAction", "uiAction")
                    evaluate(js, "__emit(${JSONObject.quote(event.name)},${event.data});''")
                    pump(js)
                    modalTicket = false
                }
            } catch (e: TimeoutCancellationException) {
                manager.failed(this@PluginSandbox, "运行超时，请停用或修正插件")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                manager.failed(this@PluginSandbox, e.message?.take(200) ?: "插件引擎执行失败")
            }
        }
    }

    private suspend fun evaluate(js: JavaScriptIsolate, code: String): String =
        withTimeout(2_000) { js.evaluateJavaScriptAsync(code).awaitPlugin() }

    private suspend fun pump(js: JavaScriptIsolate) {
        var turns = 0
        while (true) {
            val raw = evaluate(js, "__drain()")
            val batch = pluginRequestBatch(raw)
            if (batch.length() == 0) return
            require(batch.length() <= 16 && ++turns <= 32) { "插件调用过多" }
            val replies = StringBuilder()
            for (i in 0 until batch.length()) {
                val request = batch.getJSONObject(i)
                val id = request.getLong("id")
                val method = request.getString("method")
                val args = request.getJSONObject("args")
                val now = SystemClock.elapsedRealtime()
                if (now - lastWindow > 60_000) { calls = 0; lastWindow = now }
                require(++calls <= 300) { "插件请求频率超限" }
                val result = manager.dispatch(this, method, args)
                if (!manager.visible(this)) return
                replies.append("__reply(").append(id).append(',').append(result).append(");\n")
            }
            evaluate(js, replies.append("''").toString())
        }
    }

    fun emit(event: String, data: JSONObject) {
        if (destroyed) return
        if (events.trySend(Event(event, data, SystemClock.elapsedRealtime())).isFailure && !destroyed) manager.failed(this, "插件未能及时处理前台事件，请重新启用")
    }

    fun destroy() {
        destroyed = true
        clientConfig = null
        events.close()
        job.cancel()
        isolate?.close()
        isolate = null
    }
}
