package dev.fishpi.mobile.data

import dev.fishpi.mobile.data.account.accountData
import dev.fishpi.mobile.domain.session.safeIdentityError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object StreamNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun open(owner: Long, kind: Int, articleId: String?): String
    external fun next(stream: Long): String
    external fun refresh(stream: Long): Boolean
    external fun presence(stream: Long, active: Boolean): Boolean
    external fun close(stream: Long)
}

internal abstract class SessionStream(private val kind: Int, private val articleId: String? = null) {
    private val lock = Any()
    private var id = 0L
    private var generation = 0L
    private var job: Job? = null
    private var desired: Boolean? = null
    private var pendingRefresh = false

    fun start(scope: CoroutineScope, owner: Long, deliver: suspend (JSONObject) -> Unit) {
        stop()
        val ticket = synchronized(lock) { ++generation }
        val reader = scope.launch(Dispatchers.IO) {
            var opened = 0L
            try {
                opened = accountData(StreamNative.open(owner, kind, articleId)).getLong("handle")
                synchronized(lock) {
                    if (generation != ticket) return@launch
                    id = opened
                    desired?.let { StreamNative.presence(opened, it) }
                    if (pendingRefresh) StreamNative.refresh(opened)
                    pendingRefresh = false
                }
                coroutineScope {
                    val stream = opened
                    val closer = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                        try { awaitCancellation() } finally { StreamNative.close(stream) }
                    }
                    try {
                        while (true) {
                            val frame = accountData(StreamNative.next(stream))
                            withContext(Dispatchers.Main.immediate) {
                                if (synchronized(lock) { generation == ticket }) deliver(frame)
                            }
                        }
                    } finally { closer.cancel() }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                withContext(Dispatchers.Main.immediate) {
                    if (synchronized(lock) { generation == ticket }) {
                        deliver(JSONObject().put("type", "ended").put("error", JSONObject().put("message", safeIdentityError(e, "实时订阅已中断"))))
                    }
                }
            } finally {
                synchronized(lock) { if (id == opened) id = 0L }
                if (opened != 0L) StreamNative.close(opened)
            }
        }
        synchronized(lock) { if (ticket == generation) job = reader else reader.cancel() }
    }

    fun running(): Boolean = synchronized(lock) { job?.isActive == true }

    fun stop() = synchronized(lock) {
        generation++
        job?.cancel(); job = null
        val stream = id
        id = 0L; desired = null; pendingRefresh = false
        if (stream != 0L) StreamNative.close(stream)
    }

    fun refresh(): Boolean = synchronized(lock) {
        if (id != 0L) StreamNative.refresh(id) else (job?.isActive == true).also { pendingRefresh = it }
    }

    fun presence(active: Boolean): Boolean = synchronized(lock) {
        desired = active
        if (id != 0L) StreamNative.presence(id, active) else job?.isActive == true
    }
}

internal inline fun <T> JSONObject.streamRows(key: String = "rows", parse: (JSONObject) -> T): List<T> = getJSONArray(key).mapObjects(parse)
internal fun JSONObject.streamText(key: String): String? = if (isNull(key)) null else getString(key)
internal fun JSONObject.streamError(): String {
    val error = getJSONObject("error")
    val delay = error.optLong("retryAfter", 0L)
    return error.getString("message") + if (delay > 0) "（请在 ${delay} 秒后重试）" else ""
}
