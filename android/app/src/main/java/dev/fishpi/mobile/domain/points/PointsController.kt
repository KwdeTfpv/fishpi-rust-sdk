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
import dev.fishpi.mobile.domain.command.CommandOrder
import dev.fishpi.mobile.domain.command.CommandStorageFailure
import dev.fishpi.mobile.domain.command.rejectedCommand
import java.util.UUID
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
    private val keys = CommandKeyStore(context, handle, "points-command-keys")
    private var generation = 0L
    private var invitationOrder: CommandOrder? = null
    private var renameOrder: CommandOrder? = null
    private val _state = MutableStateFlow(PointsState())
    val state = _state.asStateFlow()
    private var loadJob: Job? = null
    private var ledgerJob: Job? = null
    private var active = true

    fun load(refresh: Boolean = false) {
        val current = _state.value
        if (!refresh && (current.loading || current.refreshing)) return
        val version = ++generation
        loadJob?.cancel()
        ledgerJob?.cancel()
        _state.update {
            it.copy(refreshing = it.loaded, loading = !it.loaded, ledgerLoading = false, ledgerError = null, error = null)
        }
        loadJob = scope.launch {
            try {
                val overview = account.overview(todayStart())
                if (!active || version != generation) return@launch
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
                if (!active || version != generation) return@launch
                _state.update {
                    it.copy(loading = false, refreshing = false, error = pointsError(error, "积分概览读取失败。"))
                }
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (!current.loaded || current.loading || current.refreshing || current.ledgerLoading || !current.more) return
        val version = generation
        ledgerJob?.cancel()
        _state.update { it.copy(ledgerLoading = true, ledgerError = null) }
        ledgerJob = scope.launch {
            val next = current.page + 1
            try {
                val page = account.ledger(next.toInt())
                if (!active || version != generation) return@launch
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
                if (!active || version != generation) return@launch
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
        _state.update { it.copy(busy = true, message = null) }
        scope.launch {
            try {
                val original = keys.pending("invitation-purchase")
                val quote = original?.let { InvitationQuote(it.price, null, recovering = true) }
                    ?: account.invitationQuote(UUID.randomUUID().toString())
                if (!active) return@launch
                invitationOrder = original
                _state.update { it.copy(busy = false, invitationQuote = quote) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.update { it.copy(busy = false, message = pointsError(error, "邀请码报价失败。")) }
            }
        }
    }

    fun acknowledge() {
        val current = _state.value
        if (current.busy) return
        val original = when {
            current.invitationQuote?.recovering == true -> invitationOrder
            current.rename?.quote?.recovering == true -> renameOrder
            else -> null
        } ?: return
        _state.update { it.copy(busy = true, invitationQuote = null, rename = null) }
        scope.launch {
            val message = keys.acknowledge(original)
            _state.update { it.copy(busy = false, message = message) }
            load(refresh = true)
        }
    }

    fun cancelInvitationQuote() {
        _state.update { it.copy(invitationQuote = null) }
    }

    fun purchaseInvitation() {
        val quote = _state.value.invitationQuote ?: return
        if (_state.value.busy) return
        val parts = listOf("invitation-purchase")
        submitOrder(parts, quote.costPoints, invitationOrder, account::invitationPurchase) { receipt, warning ->
            _state.update {
                it.copy(
                    busy = false,
                    invitationQuote = null,
                    invitationReceipt = receipt,
                    message = "邀请码已生成，扣除 ${receipt.paidPoints} 积分。" + warning,
                )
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
            try {
                val key = keys.key(parts)
                val receipt = account.useBagItem(code, key)
                val warning = keys.clear(parts, key)
                if (!active) return@launch
                val text = if (receipt.kind == "patch") {
                    "补签成功，连续签到 ${receipt.streak} 天，起始日 ${receipt.streakStart}。"
                } else {
                    "已使用，剩余免签 ${receipt.remainingDays} 天。"
                }
                _state.update { it.copy(busy = false, message = text + warning) }
                load(refresh = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.update { it.copy(busy = false, message = pointsError(error, "使用结果未知，请刷新核对。")) }
            }
        }
    }


    fun requestRenameQuote(name: String, useCard: Boolean) {
        val current = _state.value
        if (current.busy) return
        val value = name.trim()
        val mode = if (useCard) 1 else 0
        _state.update { it.copy(busy = true, message = null) }
        scope.launch {
            try {
                val original = keys.pending("rename")
                val quote = if (original != null) {
                    val card = original.request[1] == "1"
                    RenameQuote(if (card) "card" else "points", original.request[2], null, 0, original.price, true)
                } else {
                    if (!value.matches(Regex("[A-Za-z0-9-]{1,64}"))) {
                        _state.update { it.copy(busy = false, message = "用户名须为 1–64 位字母、数字或连字符。") }
                        return@launch
                    }
                    account.renameQuote(value, mode, UUID.randomUUID().toString())
                }
                if (!active) return@launch
                renameOrder = original
                _state.update { it.copy(busy = false, rename = PendingRename(quote.name, quote.mode == "card", quote)) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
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
        val price = if (pending.useCard) 1L else pending.quote.costPoints?.takeIf { it > 0 } ?: return
        submitOrder(parts, price, renameOrder, { account.rename(pending.name, mode, it) }) { receipt, warning ->
            _state.update {
                it.copy(busy = false, rename = null, renameReceipt = receipt, message = "用户名已更新。" + warning)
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

    private fun <T> submitOrder(
        parts: List<String>,
        price: Long,
        original: CommandOrder?,
        send: suspend (String) -> T,
        accepted: (T, String) -> Unit,
    ) {
        _state.update { it.copy(busy = true, message = null) }
        scope.launch {
            var submitted: CommandOrder? = null
            try {
                val order = keys.begin(parts, price, original)
                submitted = order
                val receipt = send(order.key)
                val warning = keys.finish(order)
                if (!active) return@launch
                accepted(receipt, warning)
                load(refresh = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                val hint = when {
                    submitted == null -> ""
                    error.rejectedCommand() -> keys.finish(submitted)
                    else -> "结果待核实，请先核对积分流水。再次进入将恢复原操作。"
                }
                _state.update {
                    it.copy(busy = false, invitationQuote = null, rename = null, message = pointsError(error, "操作未完成。") + hint)
                }
            }
        }
    }

    private fun todayStart(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

internal fun pointsError(error: Throwable, fallback: String): String = when (error) {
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
