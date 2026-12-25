package dev.fishpi.mobile.domain.member

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import dev.fishpi.mobile.data.MemberLevel
import dev.fishpi.mobile.data.MemberStatus
import dev.fishpi.mobile.data.MembershipAccount
import dev.fishpi.mobile.data.MembershipQuote
import dev.fishpi.mobile.data.MembershipReceipt
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.domain.command.CommandOrder
import dev.fishpi.mobile.domain.command.CommandStorageFailure
import dev.fishpi.mobile.domain.command.rejectedCommand
import java.util.UUID
import dev.fishpi.mobile.domain.command.CommandKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class MembershipState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val refreshing: Boolean = false,
    val error: String? = null,
    val status: MemberStatus? = null,
    val currentLevel: MemberLevel? = null,
    val levels: List<MemberLevel> = emptyList(),
    val quote: MembershipQuote? = null,
    val pending: CommandOrder? = null,
    val quoting: Boolean = false,
    val purchasing: Boolean = false,
    val receipt: MembershipReceipt? = null,
    val styleOpen: Boolean = false,
    val styleSaving: Boolean = false,
    val message: String? = null,
)

@Composable
internal fun rememberMembershipController(handle: Long): MembershipController = key(handle) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    remember(handle, scope) { MembershipController(context, handle, scope) }
}

internal class MembershipController(
    context: Context,
    private val handle: Long,
    private val scope: CoroutineScope,
) {
    private val account = MembershipAccount(handle)
    private val keys = CommandKeyStore(context, handle, "membership-command-keys")
    private var order: CommandOrder? = null
    private val _state = MutableStateFlow(MembershipState())
    val state = _state.asStateFlow()
    private var loadJob: Job? = null
    private var quoteJob: Job? = null
    private var active = true

    fun load(refresh: Boolean = false) {
        val current = _state.value
        if (current.loading || current.refreshing) return
        loadJob?.cancel()
        _state.update {
            if (it.loaded) it.copy(refreshing = true, error = null) else it.copy(loading = true, error = null)
        }
        loadJob = scope.launch {
            try {
                val pending = keys.pending("membership")
                _state.update { it.copy(pending = pending) }
                val overview = account.overview()
                if (!active) return@launch
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        loaded = true,
                        error = null,
                        status = overview.status,
                        currentLevel = overview.level
                            ?: overview.levels.firstOrNull { level -> level.code == overview.status.levelCode },
                        levels = overview.levels,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        error = memberError(error, "会员信息读取失败。"),
                    )
                }
            }
        }
    }

    fun acknowledge(pending: CommandOrder) {
        val current = _state.value
        if (current.pending != pending || current.loading || current.refreshing || current.quoting || current.purchasing || current.quote != null) return
        _state.update { it.copy(quoting = true) }
        scope.launch {
            val message = keys.acknowledge(pending)
            _state.update { it.copy(quoting = false, message = message) }
            load(refresh = true)
        }
    }

    fun recover() {
        val pending = _state.value.pending ?: return
        review(pending.request[1], pending.request[2])
    }

    fun requestQuote(level: MemberLevel, coupon: String) = review(level.id, coupon.trim())

    private fun review(levelId: String, coupon: String) {
        val current = _state.value
        if (current.quoting || current.purchasing || current.loading || current.refreshing) return
        if (current.pending == null && current.status?.active == true) {
            _state.update { it.copy(message = "当前会员仍在有效期内，暂不能开通新套餐。") }
            return
        }
        _state.update { it.copy(quoting = true, message = null) }
        quoteJob?.cancel()
        quoteJob = scope.launch {
            try {
                val original = keys.pending("membership")
                _state.update { it.copy(pending = original) }
                if (original != current.pending) {
                    _state.update { it.copy(quoting = false, message = "待核实记录已变化，请刷新后核对。") }
                    return@launch
                }
                val quote = account.quote(levelId, coupon, UUID.randomUUID().toString())
                if (!active) return@launch
                order = original
                _state.update { it.copy(quoting = false, quote = quote) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.update { it.copy(quoting = false, message = memberError(error, "套餐信息复核失败。")) }
            }
        }
    }

    fun cancelQuote() {
        _state.update { it.copy(quote = null) }
    }

    fun purchase() {
        val current = _state.value
        val quote = current.quote ?: return
        if (current.purchasing || current.quoting || current.refreshing || current.loading) return
        val original = order
        if (original == null && quote.membership?.active != false) return
        val parts = listOf("membership", quote.level.id, quote.coupon)
        _state.update { it.copy(purchasing = true, message = null) }
        scope.launch {
            try {
                val submitted = keys.begin(parts, quote.costPoints, original)
                _state.update { it.copy(pending = submitted) }
                val result = account.confirm(quote.level.id, quote.coupon, quote.costPoints, submitted.key)
                val message = when (result.outcome) {
                    "quote_changed" -> {
                        val warning = if (original == null) keys.finish(submitted) else "上次开通仍待核实。"
                        "套餐价格已变化，本次未提交，请重新确认。" + warning
                    }
                    "confirmed" -> {
                        val receipt = result.receipt ?: throw AccountFailure("protocol")
                        val warning = keys.finish(submitted)
                        _state.update { it.copy(receipt = receipt) }
                        "会员开通成功。" + warning
                    }
                    else -> {
                        val error = result.failure ?: throw AccountFailure("protocol")
                        if (!error.rejectedCommand()) throw error
                        memberError(error, "开通未成功。") + keys.finish(submitted)
                    }
                }
                _state.update { it.copy(purchasing = false, quote = null, pending = null, message = message) }
                load(refresh = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.update {
                    it.copy(
                        purchasing = false, quote = null,
                        message = memberError(error, "开通结果未知，请刷新核对。") +
                            if (error is CommandStorageFailure) "" else "请先核对会员状态和积分流水，重试将沿用原请求。",
                    )
                }
            }
        }
    }

    fun openStyle() {
        _state.update { it.copy(styleOpen = true) }
    }

    fun closeStyle() {
        if (_state.value.styleSaving) return
        _state.update { it.copy(styleOpen = false) }
    }

    fun saveStyle(bold: Boolean?, underline: Boolean?, color: String) {
        val current = _state.value
        if (current.styleSaving) return
        if (bold == null && underline == null && color.isEmpty()) {
            _state.update { it.copy(message = "请选择要修改的昵称样式。") }
            return
        }
        _state.update { it.copy(styleSaving = true, message = null) }
        val parts = listOf(
            "membership-style",
            bold?.toString() ?: "-",
            underline?.toString() ?: "-",
            color,
        )
        scope.launch {
            try {
                val key = keys.key(parts)
                account.updateStyle(bold, underline, color, key)
                val warning = keys.clear(parts, key)
                if (!active) return@launch
                _state.update {
                    it.copy(styleSaving = false, styleOpen = false, message = "昵称样式已更新。" + warning)
                }
                load(refresh = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                if (!active) return@launch
                _state.update {
                    it.copy(
                        styleSaving = false,
                        styleOpen = false,
                        message = memberError(error, "昵称样式保存失败。"),
                    )
                }
            }
        }
    }

    fun clearReceipt() {
        _state.update { it.copy(receipt = null) }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    fun close() {
        active = false
        loadJob?.cancel()
        quoteJob?.cancel()
    }
}

internal fun memberError(error: Throwable, fallback: String): String = when (error) {
    is CommandStorageFailure -> error.message ?: fallback
    is AccountFailure -> when (error.kind) {
        "expired" -> "会话已失效，请重新登录。"
        "network" -> "网络请求未获确认，请检查连接后重试。"
        "storage" -> "账号存储不可用，请检查设备状态。"
        "protocol" -> "服务响应不符合协议，请刷新后核对。"
        "invalid" -> error.message?.takeIf { it.isNotBlank() } ?: fallback
        else -> when (error.status) {
            401 -> "会话已失效，请重新登录。"
            403 -> "当前账号无权执行此操作。"
            409 -> error.message?.takeIf { it.isNotBlank() } ?: "操作冲突，请刷新后重试。"
            429 -> "请求过于频繁，请稍后再试。"
            else -> error.message?.takeIf { it.isNotBlank() } ?: fallback
        }
    }
    else -> fallback
}
