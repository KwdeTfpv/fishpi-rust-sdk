package dev.fishpi.mobile.domain.session

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.AccountRepository
import dev.fishpi.mobile.data.account.CredentialSlot
import dev.fishpi.mobile.data.account.StoredAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

internal data class AccountChoice(val handle: String, val name: String, val avatar: String, val current: Boolean, val slotId: String)

internal fun safeIdentityError(failure: Throwable, fallback: String): String {
    val e = failure as? AccountFailure ?: return fallback
    return when {
        e.code == "logout_cleanup" -> e.message ?: "已退出，请手动移除本机账号记录。"
        e.sessionRetained == false -> e.message ?: "本机已结束此会话，服务器的退出结果未确认；可在登录设备中核对。"
        e.sessionRetained == true -> "未能退出，当前账号仍保留，请稍后重试。"
        e.code == "identity_mismatch" -> "凭据与所选账号不符，请移除本机记录并重新登录。"
        e.kind == "mfa_required" || e.code == "mfa_required" -> "此账号已开启两步验证，请输入动态验证码。"
        e.kind == "expired" -> "此会话已失效，请重新登录。"
        e.kind == "storage" -> "无法访问系统保护的账号记录。请先检查设备存储和解锁状态。"
        e.kind == "local" -> "本机登录组件出错，请重试；反复出现请重启 App。"
        e.kind == "invalid" -> "登录信息未通过校验，请检查账号与密码。"
        e.kind == "internal" -> "本机登录服务不可用，请重启 App 后重试。"
        e.code == "session_busy" || e.code == "logout_in_progress" -> "上一次账号操作仍在进行，请稍后重试。"
        e.code == "invalid_mfa_code" -> "两步验证码无效或已过期，请输入当前验证码。"
        e.code == "invalid_credentials" -> "账号或密码未通过验证。"
        e.status == 418 -> "站点拒绝了 App 的请求（HTTP 418），未返回账号或两步验证的核验结果。"
        e.code == "insufficient_scope" -> "当前登录方式未获此项权限。"
        e.code == "too_many_attempts" -> "尝试次数过多，请稍后再试。"
        e.status == 429 -> e.retryAfter?.let { "请求过于频繁，请在 $it 秒后重试。" } ?: "请求过于频繁，请稍后再试。"
        e.status == 403 -> "当前会话无权执行此操作。"
        e.status != null && e.status in 500..599 -> "站点暂时无法完成登录，请稍后重试。"
        e.status == 404 -> "服务端未提供对应接口（HTTP 404），请更新客户端。"
        e.kind == "api" -> e.message?.takeIf { it.isNotBlank() } ?: "服务端拒绝了此次请求（HTTP ${e.status}）。"
        e.status != null && e.status in 400..499 -> "服务端拒绝了此次请求（HTTP ${e.status}）。"
        e.kind == "network" -> "网络连接中断；如已提交操作，请先核对结果。"
        e.kind == "protocol" -> "服务器响应与当前协议不符，未确认此次操作。"
        else -> fallback
    }
}

internal class Identity(
    context: Context,
    private val scope: CoroutineScope,
    private val ownerChanged: (AppSession?, AppSession?) -> Unit,
) {
    private val repository = AccountRepository.get(context)
    var session by mutableStateOf(repository.accounts.value.current)
        private set
    var saved by mutableStateOf(repository.accounts.value.saved)
        private set
    val choices get() = saved.map { AccountChoice(it.userName, it.displayName.ifBlank { it.userName }, it.avatarUrl, it.slotId == session?.slotId, it.slotId) }
    val ownerName get() = session?.user?.displayName.orEmpty()
    val ownerHandle get() = session?.user?.userName.orEmpty()
    var adding by mutableStateOf(false)
        private set
    var restoring by mutableStateOf(session == null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    var mfaRequired by mutableStateOf(false)
        private set
    var canRetryStartup by mutableStateOf(false)
        private set
    private var task: Job? = null
    private var generation = 0L
    private val observe = scope.launch {
        repository.accounts.collect { value ->
            saved = value.saved
            if (value.current?.handle != session?.handle) {
                val before = session
                session = value.current
                ownerChanged(before, value.current)
                adding = false; mfaRequired = false; canRetryStartup = false
            }
            if (value.current == null && value.endedMessage != null) error = value.endedMessage
        }
    }

    fun clearMessage() { error = null; notice = null }
    fun credentialsChanged() { mfaRequired = false; clearMessage() }
    fun cancelAttempt() { generation++; task?.cancel(); task = null; busy = false; restoring = false; credentialsChanged() }
    fun deactivate() { cancelAttempt(); observe.cancel() }
    fun beginAdd() { if (!busy) { cancelAttempt(); adding = true } }
    fun endAdd() { if (!busy) { cancelAttempt(); adding = false } }

    private fun attempt(fallback: String, block: suspend () -> Unit) {
        if (busy) return
        val request = ++generation
        busy = true; clearMessage()
        task = scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (generation == request) {
                    val failure = e as? AccountFailure
                    android.util.Log.w("FishPiLogin", "account operation failed kind=${failure?.kind} code=${failure?.code} status=${failure?.status}", e)
                    error = safeIdentityError(e, fallback)
                }
            }
            finally { if (generation == request) { busy = false; restoring = false } }
        }
    }

    fun startup() {
        if (busy) return
        restoring = session == null
        attempt("无法恢复本机账号，请检查存储或重新登录。") {
            try { repository.startup(); canRetryStartup = false }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                canRetryStartup = e !is AccountFailure || (e.kind != "expired" && e.code != "identity_mismatch")
                throw e
            }
        }
    }
    fun retryStartup() = startup()
    fun choose(choice: AccountChoice) { saved.firstOrNull { it.slotId == choice.slotId }?.let(::chooseSaved) }
    fun chooseSaved(account: StoredAccount) {
        if (account !in saved || busy) return
        if (account.slotId == session?.slotId) { endAdd(); return }
        attempt("无法切换账号；原账号未改变。") { repository.choose(account.slotId) }
    }
    fun login(name: String, password: String, mfa: String) {
        attempt("未能完成登录，无法确认原因。") {
            try { repository.password(name.trim(), password, mfa.trim().ifBlank { null }) }
            catch (e: AccountFailure) { if (e.kind == "mfa_required" || e.code == "mfa_required") mfaRequired = true; throw e }
        }
    }
    suspend fun exchangeScan(exchange: (CredentialSlot) -> String) {
        if (busy) throw AccountFailure("invalid")
        busy = true; clearMessage()
        try { repository.exchange(session?.handle, exchange) } finally { busy = false }
    }
    fun remove(choice: AccountChoice) {
        if (choice.current || choices.none { it.slotId == choice.slotId && !it.current }) return
        attempt("无法移除本机记录。") { repository.remove(choice.slotId); notice = "已从本机移除该账号。" }
    }
    fun logout() {
        val owner = session ?: return
        attempt("服务器未接受退出请求，当前会话仍保留。") { repository.logout(owner); notice = "已退出当前账号。" }
    }
}
