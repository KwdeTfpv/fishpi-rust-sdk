package dev.fishpi.mobile.ui.looks

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import dev.fishpi.mobile.domain.appearance.AppearanceQuote
import dev.fishpi.mobile.feature.chat.appearance.AppearancePurchaseUiState
import dev.fishpi.mobile.feature.chat.appearance.appearanceDate
import dev.fishpi.mobile.ui.kit.*

@Composable
internal fun ConfirmDuration(name: String, quotes: List<AppearanceQuote>, balance: Long?, dismiss: () -> Unit, confirm: (AppearanceQuote) -> Unit) {
    var selection by remember(quotes) { mutableStateOf(quotes.firstOrNull()) }
    KitDialog(
        onDismissRequest = dismiss,
        title = "确认购买 · $name",
        actions = {
            KitTextAction("取消", dismiss, compact = true)
            val q = selection
            KitTextAction("支付 ${q?.points ?: "—"} 积分", { if (q != null) confirm(q) }, enabled = q != null && balance != null && balance >= q.points, compact = true)
        },
    ) {
        for (q in quotes) KitChip("${q.days} 天 · ${q.points} 积分", selection == q, { selection = q })
        selection?.let { q ->
            Text(
                when {
                    balance == null -> "正在读取余额…"
                    balance < q.points -> "余额不足，还差 ${q.points - balance} 积分。"
                    else -> "余额 $balance 积分，购买后剩余 ${balance - q.points} 积分。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (balance != null && balance < q.points) Kit.colors.danger else Kit.colors.muted,
            )
        }
        Text("购买后不会自动续费，也不会自动装备。")
    }
}

@Composable
internal fun PurchaseStatus(p: AppearancePurchaseUiState, busy: Boolean, check: () -> Unit, dismiss: () -> Unit, later: () -> Unit) {
    var acknowledge by remember(p) { mutableStateOf(false) }
    val close: () -> Unit = { if (!busy) { if (p is AppearancePurchaseUiState.Review && !p.checking) later() else if (p !is AppearancePurchaseUiState.Review && p !is AppearancePurchaseUiState.Submitting) dismiss() } }
    KitDialog(
        onDismissRequest = close,
        title = when (p) {
            is AppearancePurchaseUiState.Submitting -> "正在购买"
            is AppearancePurchaseUiState.Confirmed -> "购买成功"
            is AppearancePurchaseUiState.Review -> "需要核对"
            is AppearancePurchaseUiState.Declined -> "购买未完成"
        },
        actions = {
            when (p) {
                is AppearancePurchaseUiState.Review -> if (p.inventory == null) {
                    KitTextAction(if (p.checking) "正在查询…" else "查询权益", check, enabled = !busy && !p.checking, compact = true)
                } else {
                    KitTextAction(if (acknowledge) "确认结束核对" else "我已核对", { if (acknowledge) dismiss() else acknowledge = true }, enabled = !busy && !p.checking, compact = true)
                }
                is AppearancePurchaseUiState.Submitting -> Unit
                else -> KitTextAction("完成", dismiss, compact = true)
            }
            if (p is AppearancePurchaseUiState.Review) KitTextAction("稍后再说", later, enabled = !p.checking, compact = true)
        },
    ) {
        Text("商品 ${p.quote.productId} · ${p.quote.days} 天 · ${p.quote.points} 积分")
        when (p) {
            is AppearancePurchaseUiState.Submitting -> Text("正在确认订单，请稍候。")
            is AppearancePurchaseUiState.Confirmed -> {
                Text("已支付 ${p.receipt.paidPoints} 积分。")
                Text("有效期至 ${appearanceDate(p.receipt.expiresAt)}，可在列表中使用。")
            }
            is AppearancePurchaseUiState.Declined -> Text(p.reason)
            is AppearancePurchaseUiState.Review -> {
                Text(p.reason)
                Text("这笔购买还没确认到账。核对只会查询当前权益，不会重复扣费。")
                p.inventory?.let { inventory ->
                    Text("购买前有效期：${p.previousExpiry?.let(::appearanceDate) ?: "无记录"}")
                    Text("现在有效期：${inventory.expiry(p.quote.productId)?.let(::appearanceDate) ?: "无记录"}，余额 ${inventory.balance} 积分。")
                    if (acknowledge) Text("结束后如需再次购买，会生成新的订单。")
                }
            }
        }
    }
}
