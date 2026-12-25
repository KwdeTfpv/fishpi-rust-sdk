package dev.fishpi.mobile.domain.session

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.ScanNative
import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal enum class ScanState(val wire: String) {
    Waiting("waiting"), Claimed("claimed"), AppConfirmed("app_confirmed"), Approved("web_approved"), Consumed("consumed"), Denied("denied");
}
internal data class ReviewedAccount(val id: String, val name: String, val nickname: String)
internal data class ScanSnapshot(val state: ScanState, val expiresAt: Long, val account: ReviewedAccount?, val qr: String?)
internal enum class ScanPage { Initial, RetryClaim, Active, Finished }
private enum class ScanAction { Open, Claim, Create, Status, Decide, Exchange }

private class ScanHandle(private val issuer: Boolean) : AutoCloseable {
    private var id = 0L
    private var closed = false
    @Synchronized fun attach(result: String) {
        val next = accountData(result).getLong("flow")
        if (next <= 0) throw AccountFailure("protocol")
        if (closed || id != 0L) { ScanNative.close(next, issuer); throw CancellationException() }
        id = next
    }
    @Synchronized fun get(): Long = id.takeIf { !closed && it > 0 } ?: throw CancellationException()
    @Synchronized override fun close() {
        closed = true
        if (id != 0L) ScanNative.close(id, issuer)
        id = 0
    }
}

internal class OfficialScan(private val issuer: Long? = null) : AutoCloseable {
    private val handle = ScanHandle(issuer != null)
    private var deadline = Long.MAX_VALUE
    private var nextRead = 0L
    private var retryAt = 0L
    private var failures = 0
    private var exchangeAttempted = false
    private var reviewed: String? = null
    private var disposed = false
    var exchanged by mutableStateOf(false); private set
    var page by mutableStateOf(ScanPage.Initial); private set
    var snapshot by mutableStateOf<ScanSnapshot?>(null); private set
    var busy by mutableStateOf(false); private set
    var reading by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null); private set
    var checkRequired by mutableStateOf(false); private set
    var seconds by mutableStateOf(0L); private set
    var totalSeconds by mutableStateOf(0L); private set
    var throttled by mutableStateOf(false); private set
    val canDecide get() = page == ScanPage.Active && !busy && !checkRequired && !throttled
    val canExchange get() = canDecide && issuer == null && snapshot?.state == ScanState.Approved && reviewed != null && reviewed == snapshot?.account?.id && !exchangeAttempted

    override fun close() { disposed = true; handle.close() }
    private fun finish(reason: String) {
        page = ScanPage.Finished; message = reason
        snapshot = snapshot?.copy(qr = null)
        handle.close()
    }
    fun updateTime() = tick()
    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        throttled = now < retryAt
        val current = snapshot ?: return
        if (page != ScanPage.Active) return
        val left = minOf(current.expiresAt - System.currentTimeMillis(), deadline - now).coerceAtLeast(0L)
        seconds = if (left == 0L) 0L else 1L + (left - 1L) / 1000L
        if (seconds == 0L && !busy) finish("登录码已到期，请重新生成。")
    }
    private fun apply(data: JSONObject) {
        val state = ScanState.entries.firstOrNull { it.wire == data.getString("state") } ?: throw AccountFailure("protocol")
        val expires = data.getLong("expiresAt")
        if (expires <= 0L) throw AccountFailure("protocol")
        val account = if (issuer == null) data.getJSONObject("account").let {
            ReviewedAccount(it.getString("id"), it.getString("name"), if (it.isNull("nickname")) "" else it.getString("nickname"))
        } else null
        val qr = if (issuer != null && state == ScanState.Waiting) data.getString("qr") else null
        if (snapshot == null) {
            val now = SystemClock.elapsedRealtime()
            deadline = now + (expires - System.currentTimeMillis()).coerceIn(0L, Long.MAX_VALUE - now)
            totalSeconds = ((expires - System.currentTimeMillis()) / 1000L).coerceAtLeast(1L)
        }
        snapshot = ScanSnapshot(state, expires, account, qr)
        page = ScanPage.Active; failures = 0; checkRequired = false; message = null
        nextRead = SystemClock.elapsedRealtime() + 2500L
        when (state) {
            ScanState.Consumed -> finish(if (issuer == null) "这张码已被使用，不能再登录。" else "另一台设备已完成登录。")
            ScanState.Denied -> finish("本次扫码登录已被拒绝。")
            else -> Unit
        }
    }
    private fun failed(action: ScanAction, failure: Exception) {
        val e = failure as? AccountFailure
        val status = e?.status
        val reason = when {
            status == 410 -> "这张码已过期、已被拒绝或已被使用。"
            status == 404 -> "找不到该扫码请求。"
            status == 403 || status == 401 || e?.kind == "expired" -> "登录会话失效、权限不足，或这台设备还没对上这张码。"
            status == 409 -> "扫码状态冲突，或这张码已被另一台设备使用。"
            status == 422 -> "扫码参数不符合官方协议。"
            status == 429 -> e.retryAfter?.let { "请求过于频繁，请在 $it 秒后重试。" } ?: "请求过于频繁，请稍候。"
            e?.code == "logout_in_progress" -> "发码账号正在退出。"
            e?.code == "identity_mismatch" -> "返回的账号与本机确认的账号不符。"
            e?.kind == "storage" -> "无法安全保存账号。"
            e?.kind == "protocol" -> "服务返回了无法核验的扫码信息。"
            e?.kind == "network" || status == 503 -> "暂时无法联系扫码服务。"
            else -> "未能完成本次扫码操作。"
        }
        if (action == ScanAction.Exchange) {
            finish("$reason 本次登录可能已完成，请勿重复提交；如仍未登录，请生成新码后重新扫码。")
            return
        }
        if (action == ScanAction.Open || action == ScanAction.Create) {
            finish(when {
                action == ScanAction.Open && e?.kind == "invalid" -> if (issuer == null) "不是官方 V3 客户端登录码。" else "仅有发码权限的第一方密码登录会话可以为另一台设备发码。"
                action == ScanAction.Create -> "$reason 未取得新码，无法批准该请求。"
                else -> reason
            }); return
        }
        if (status in setOf(401, 403, 404, 410, 422) || e?.kind in setOf("protocol", "expired", "storage") || (status == 409 && action == ScanAction.Claim)) {
            finish("$reason 请重新生成二维码。"); return
        }
        val now = SystemClock.elapsedRealtime()
        val retrySeconds = (e?.retryAfter ?: if (status == 429) 5L else 0L).coerceIn(0L, (Long.MAX_VALUE - now) / 1000L)
        retryAt = now + retrySeconds * 1000L
        nextRead = maxOf(retryAt, now + (2500L shl failures.coerceAtMost(3)))
        failures = (failures + 1).coerceAtMost(3)
        when (action) {
            ScanAction.Claim -> { page = ScanPage.RetryClaim; message = "$reason 可以重新检查这张码对应的账号。" }
            ScanAction.Decide -> { checkRequired = true; message = "$reason 决定可能已生效，将先查询结果，不会自动重提。" }
            else -> { checkRequired = true; message = "$reason 将继续查询，不会自动提交确认。" }
        }
    }
    private suspend fun perform(action: ScanAction, block: suspend () -> Unit) {
        tick()
        if (disposed || busy || throttled || page == ScanPage.Finished) return
        busy = true; reading = action == ScanAction.Status
        try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { if (!disposed) failed(action, error) }
        finally { busy = false; reading = false; if (!disposed) tick() }
    }
    private suspend fun response(call: () -> String): JSONObject = withContext(Dispatchers.IO) { accountData(call()) }
    suspend fun scan(raw: String) {
        if (issuer != null || page != ScanPage.Initial || busy) return
        perform(ScanAction.Open) { withContext(Dispatchers.IO) { handle.attach(ScanNative.openApp(raw)) }; page = ScanPage.RetryClaim }
        if (page == ScanPage.RetryClaim) claim()
    }
    suspend fun claim() {
        if (page != ScanPage.RetryClaim || issuer != null) return
        perform(ScanAction.Claim) { apply(response { ScanNative.claim(handle.get()) }) }
    }
    suspend fun create() {
        val owner = issuer ?: return
        if (page != ScanPage.Initial || busy) return
        perform(ScanAction.Open) { withContext(Dispatchers.IO) { handle.attach(ScanNative.openWebsite(owner)) } }
        if (page == ScanPage.Initial) perform(ScanAction.Create) { apply(response { ScanNative.createRequest(owner, handle.get()) }) }
    }
    suspend fun refresh() {
        if (page != ScanPage.Active) return
        perform(ScanAction.Status) {
            apply(response { if (issuer == null) ScanNative.appStatus(handle.get()) else ScanNative.websiteStatus(issuer, handle.get()) })
        }
    }
    suspend fun poll() {
        tick()
        if (page == ScanPage.Active && SystemClock.elapsedRealtime() >= nextRead) refresh()
    }
    suspend fun decide(allow: Boolean, accountId: String? = null) {
        if (!canDecide || exchangeAttempted) return
        val current = snapshot ?: return
        if (allow && issuer != null && current.state != ScanState.AppConfirmed) return
        if (allow && issuer == null && (accountId == null || accountId != current.account?.id || current.state != ScanState.Claimed)) return
        perform(ScanAction.Decide) {
            if (allow && issuer == null) reviewed = accountId
            apply(response {
                when {
                    issuer != null -> ScanNative.websiteDecision(issuer, handle.get(), allow)
                    allow -> ScanNative.confirmAccount(handle.get(), requireNotNull(accountId))
                    else -> ScanNative.denyApp(handle.get())
                }
            })
        }
    }
    suspend fun exchange(identity: Identity) {
        if (!canExchange) return
        perform(ScanAction.Exchange) {
            exchangeAttempted = true
            identity.exchangeScan { slot -> ScanNative.exchange(handle.get(), slot) }
            exchanged = true
            finish("已使用核对过的账号登录此设备。")
        }
    }
}
