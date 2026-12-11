package dev.fishpi.mobile.domain.points

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import dev.fishpi.mobile.data.InvitationQuote
import dev.fishpi.mobile.data.InvitationReceipt
import dev.fishpi.mobile.data.InvitationStatusView
import dev.fishpi.mobile.data.PointBagItem
import dev.fishpi.mobile.data.PointLedgerRow
import dev.fishpi.mobile.data.PointsAccount
import dev.fishpi.mobile.data.RenameQuote
import dev.fishpi.mobile.data.RenameReceipt
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.AccountRepository
import dev.fishpi.mobile.domain.command.CommandKeyStore
import java.util.Calendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch


internal data class PendingRename(val name: String, val useCard: Boolean, val quote: RenameQuote)

internal data class PointsState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val refreshing: Boolean = false,
    val error: String? = null,
    val balance: Long? = null,
    val todayCredits: Long = 0,
    val todayDebits: Long = 0,
    val rows: List<PointLedgerRow> = emptyList(),
    val page: Long = 1,
    val more: Boolean = false,
    val ledgerLoading: Boolean = false,
    val ledgerError: String? = null,
    val bag: List<PointBagItem> = emptyList(),
    val invitationCode: String? = null,
    val invitationStatus: InvitationStatusView? = null,
    val invitationChecking: Boolean = false,
    val invitationQuote: InvitationQuote? = null,
    val invitationReceipt: InvitationReceipt? = null,
    val rename: PendingRename? = null,
    val renameReceipt: RenameReceipt? = null,
    val busy: Boolean = false,
    val donationUrl: String? = null,
    val message: String? = null,
)

@Composable
internal fun rememberPointsController(handle: Long): PointsController = key(handle) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    remember(handle, scope) { PointsController(context, handle, scope) }
}

internal class PointsController(
    context: Context,
    private val handle: Long,
    private val scope: CoroutineScope,
) {
    private val account = PointsAccount(handle)
    private val accountId = AccountRepository.get(context).accounts.value.current
        ?.takeIf { it.handle == handle }
        ?.user?.userId.orEmpty()
    private val keys = CommandKeyStore(context, accountId, "points-command-keys")
    private val _state = MutableStateFlow(PointsState())
    val state = _state.asStateFlow()
    private var loadJob: Job? = null
    private var ledgerJob: Job? = null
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
                val overview = account.overview(todayStart())
                if (!active) return@launch
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        loaded = true,
                        error = null,
                        balance = overview.balance,
                        todayCredits = overview.todayCredits,
                        todayDebits = overview.todayDebits,
                        rows = overview.ledger.rows,
                        page = overview.ledger.page,
                        more = overview.ledger.more,
                        bag = overview.bag,
                        ledgerError = null,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.update {
                    it.copy(loading = false, refreshing = false, error = pointsError(error, "积分概览读取失败。"))
                }
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (!current.loaded || current.ledgerLoading || !current.more) return
        ledgerJob?.cancel()
        _state.update { it.copy(ledgerLoading = true, ledgerError = null) }
        ledgerJob = scope.launch {
            val next = current.page + 1
            try {
                val page = account.ledger(next.toInt())
                if (!active || _state.value.page != current.page) return@launch
                _state.update {
                    it.copy(
                        ledgerLoading = false,
                        rows = it.rows + page.rows,
                        page = page.page,
                        more = page.more,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.update {
                    it.copy(ledgerLoading = false, ledgerError = pointsError(error, "积分明细加载失败。"))
                }
            }
        }
    }

    fun checkInvitation(code: String) {
        val value = code.trim()
        if (value.length != 16) {
            _state.update { it.copy(message = "邀请码为 16 位字符。") }
            return
        }
        if (_state.value.invitationChecking || _state.value.busy) return
        _state.update { it.copy(invitationChecking = true, message = null) }
        scope.launch {
            try {
                val status = account.invitationStatus(value)
                if (!active) return@launch
                _state.update {
                    it.copy(invitationChecking = false, invitationCode = status.code, invitationStatus = status)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.update {
                    it.copy(invitationChecking = false, message = pointsError(error, "邀请码状态查询失败。"))
                }
            }
        }
    }

    fun clearInvitationStatus() {
        _state.update { it.copy(invitationCode = null, invitationStatus = null, invitationQuote = null) }
    }

    fun requestInvitationQuote() {
        val current = _state.value
        if (current.busy) return
        val parts = listOf("invitation-purchase")
        _state.update { it.copy(busy = true, message = null) }
        scope.launch {
            val key = keys.key(parts)
            try {
                val quote = account.invitationQuote(key)
                if (!active) return@launch
                _state.update { it.copy(busy = false, invitationQuote = quote) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                keys.clear(parts, key)
                _state.update { it.copy(busy = false, message = pointsError(error, "邀请码报价失败。")) }
            }
        }
    }

    fun cancelInvitationQuote() {
        _state.update { it.copy(invitationQuote = null) }
    }

    fun purchaseInvitation() {
        val quote = _state.value.invitationQuote ?: return
        if (_state.value.busy) return
        val parts = listOf("invitation-purchase")
        _state.update { it.copy(busy = true, message = null) }
        scope.launch {
            val key = keys.key(parts)
            try {
                val receipt = account.invitationPurchase(key)
                keys.clear(parts, key)
                if (!active) return@launch
                _state.update {
                    it.copy(
                        busy = false,
                        invitationQuote = null,
                        invitationReceipt = receipt,
                        message = "邀请码已生成，扣除 ${quote.costPoints} 积分。",
                    )
                }
                load(refresh = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                submitFailure(parts, key, error, "邀请码生成结果未知，请刷新核对。")
            }
        }
    }

    fun clearInvitationReceipt() {
        _state.update { it.copy(invitationReceipt = null) }
    }

    fun useBagItem(code: String) {
        if (_state.value.busy) return
        val parts = listOf("bag-use", code)
        _state.update { it.copy(busy = true, message = null) }
        scope.launch {
            val key = keys.key(parts)
            try {
                val receipt = account.useBagItem(code, key)
                keys.clear(parts, key)
                if (!active) return@launch
                val text = if (receipt.kind == "patch") {
                    "补签成功，连续签到 ${receipt.streak} 天，起始日 ${receipt.streakStart}。"
                } else {
                    "已使用，剩余免签 ${receipt.remainingDays} 天。"
                }
                _state.update { it.copy(busy = false, message = text) }
                load(refresh = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                submitFailure(parts, key, error, "使用结果未知，请刷新核对。")
            }
        }
    }


    fun requestRenameQuote(name: String, useCard: Boolean) {
        val current = _state.value
        if (current.busy) return
        val value = name.trim()
        if (value.isEmpty()) {
            _state.update { it.copy(message = "请输入新昵称。") }
            return
        }
        val mode = if (useCard) 1 else 0
        val parts = listOf("rename", mode.toString(), value)
        _state.update { it.copy(busy = true, message = null) }
        scope.launch {
            val key = keys.key(parts)
            try {
                val quote = account.renameQuote(value, mode, key)
                if (!active) return@launch
                _state.update { it.copy(busy = false, rename = PendingRename(quote.name, useCard, quote)) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                keys.clear(parts, key)
                _state.update { it.copy(busy = false, message = pointsError(error, "改名信息复核失败。")) }
            }
        }
    }

    fun cancelRename() {
        _state.update { it.copy(rename = null) }
    }

    fun confirmRename() {
        val pending = _state.value.rename ?: return
        if (_state.value.busy) return
        val mode = if (pending.useCard) 1 else 0
        val parts = listOf("rename", mode.toString(), pending.name)
        _state.update { it.copy(busy = true, message = null) }
        scope.launch {
            val key = keys.key(parts)
            try {
                val receipt = account.rename(pending.name, mode, key)
                keys.clear(parts, key)
                if (!active) return@launch
                _state.update {
                    it.copy(busy = false, rename = null, renameReceipt = receipt, message = "昵称已更新。")
                }
                load(refresh = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                submitFailure(parts, key, error, "改名结果未知，请刷新核对。")
            }
        }
    }

    fun clearRenameReceipt() {
        _state.update { it.copy(renameReceipt = null) }
    }

    fun requestDonation() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        scope.launch {
            try {
                val url = account.donation()
                if (!active) return@launch
                _state.update { it.copy(busy = false, donationUrl = url) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.update { it.copy(busy = false, message = pointsError(error, "捐助页面获取失败。")) }
            }
        }
    }

    fun clearDonation() {
        _state.update { it.copy(donationUrl = null) }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    fun note(message: String) {
        _state.update { it.copy(message = message) }
    }

    fun close() {
        active = false
        loadJob?.cancel()
        ledgerJob?.cancel()
    }

    private fun submitFailure(parts: List<String>, key: String, error: Throwable, unknown: String) {
        if (definitive(error)) keys.clear(parts, key)
        val detail = pointsError(error, "操作未完成。")
        val hint = if (definitive(error)) "" else " $unknown 重试将沿用原幂等键。"
        _state.update { it.copy(busy = false, message = detail + hint) }
    }

    private fun definitive(error: Throwable): Boolean {
        if (error !is AccountFailure) return false
        val status = error.status ?: return false
        return status in 400..499
    }

    private fun todayStart(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

internal fun pointsError(error: Throwable, fallback: String): String = when (error) {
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
