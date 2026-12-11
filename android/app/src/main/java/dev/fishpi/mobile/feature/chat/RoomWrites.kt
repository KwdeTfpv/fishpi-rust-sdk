package dev.fishpi.mobile.feature.chat

import dev.fishpi.mobile.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

internal class RoomWrites(
    private val handle: Long,
    private val scope: CoroutineScope,
    private val notice: (String?) -> Unit,
    private val error: (String) -> Unit,
) {
    private class Attempt(
        val label: String,
        val execute: suspend (Boolean) -> JSONObject,
        val abandon: suspend () -> Unit,
        val done: (JSONObject?) -> Unit,
        var confirm: Boolean = false,
    )
    private var pending: Attempt? = null
    private var running = false
    val busy get() = pending != null

    fun start(label: String, call: RoomCall, body: JSONObject, prepared: Boolean = false, done: (JSONObject?) -> Unit) {
        if (busy) { error("请先处理未决操作"); done(null); return }
        val key = UUID.randomUUID().toString()
        body.put("key", key)
        var ready = false
        pending = Attempt(label, { confirm ->
            if (!prepared) call.read(handle, body) else {
                if (!ready) { call.read(handle, body); ready = true }
                RoomMessagesNative::submit.read(handle, roomBody("key" to key, "confirm" to confirm))
            }
        }, { if (prepared && ready) RoomMessagesNative::discard.read(handle, roomBody("key" to key)) }, done)
        proceed()
    }

    fun proceed() {
        val a = pending ?: return
        if (running) return
        running = true
        notice(null)
        scope.launch {
            try {
                val receipt = try { a.execute(a.confirm) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    if (e.roomUnknown()) {
                        notice("${a.label}尚未得到确定回执：${e.roomReason()}。继续将使用原请求核对；放弃核对不表示操作失败。")
                    } else {
                        discard(a)
                        finish(a, null)
                        error(e.roomReason())
                    }
                    return@launch
                }
                if (receipt.optBoolean("confirmation")) {
                    a.confirm = true
                    notice("服务端要求再次确认${a.label}。继续将使用原请求及原幂等键。")
                } else finish(a, receipt)
            } finally { running = false }
        }
    }

    fun abandon() {
        val a = pending ?: return
        if (running) return
        running = true
        notice(null)
        scope.launch {
            try { discard(a); finish(a, null) } finally { running = false }
        }
    }

    private suspend fun discard(a: Attempt) {
        try { a.abandon() } catch (e: CancellationException) { throw e } catch (e: Exception) { error(e.roomReason()) }
    }

    private fun finish(a: Attempt, receipt: JSONObject?) {
        pending = null
        try { a.done(receipt) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            error(if (receipt == null) e.roomReason() else "${a.label}已有回执，更新页面失败：${e.roomReason()}")
        }
    }
}
