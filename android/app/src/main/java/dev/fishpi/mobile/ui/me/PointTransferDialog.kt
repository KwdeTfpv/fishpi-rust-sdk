package dev.fishpi.mobile.ui.me

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import dev.fishpi.mobile.feature.profile.TransferReview
import dev.fishpi.mobile.feature.profile.TransferStep
import dev.fishpi.mobile.ui.kit.*
import kotlinx.coroutines.launch

@Composable
internal fun PointTransferDialog(review: TransferReview, close: () -> Unit, settled: () -> Unit) {
    val state by review.state.collectAsState()
    val scope = rememberCoroutineScope()
    var reviewRemoval by remember(review) { mutableStateOf(false) }
    var name by remember(review) { mutableStateOf(state.lockedName.orEmpty()) }
    var amount by remember(review) { mutableStateOf("") }
    var memo by remember(review) { mutableStateOf("") }
    val debit = amount.toLongOrNull()?.takeIf { amount.all { ch -> ch in '0'..'9' } }
    val busy = state.busy
    LaunchedEffect(review) { review.inspect() }
    KitDialog(
        onDismissRequest = { if (!busy) close() },
        title = when {
            reviewRemoval -> "移除已人工核对的记录？"
            state.step == TransferStep.Receipt -> "积分转账回执"
            state.step == TransferStep.Recover -> "待核对的转账"
            state.step == TransferStep.Confirm -> "确认扣款"
            else -> "积分转账"
        },
        actions = {
            KitTextAction(if (state.step == TransferStep.Confirm || reviewRemoval) "返回" else "关闭", {
                when { reviewRemoval -> reviewRemoval = false; state.step == TransferStep.Confirm -> review.edit(); else -> close() }
            }, enabled = !busy, compact = true)
            when {
                !state.ready -> if (state.error != null) KitTextAction("重新读取", { scope.launch { review.inspect() } }, enabled = !busy, compact = true)
                reviewRemoval || state.step == TransferStep.Receipt -> KitTextAction(if (reviewRemoval) "确认已对账并移除" else "已记录回执", { scope.launch { if (review.acknowledge()) { settled(); close() } } }, enabled = !busy, compact = true)
                state.step != TransferStep.Draft -> KitTextAction(if (busy) "处理中…" else if (state.step == TransferStep.Confirm) "确认扣款" else "按原请求核对", { scope.launch { if (review.confirm()) settled() } }, enabled = !busy, compact = true)
                else -> KitTextAction(if (busy) "正在核对收款人…" else "核对转账", { debit?.let { scope.launch { review.prepare(name, it, memo) } } }, enabled = !busy && TransferReview.valid(name, debit, memo), compact = true)
            }
        },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(KitSpacing.sm)) {
            if (!state.ready) {
                if (state.error == null) Text("正在读取本机转账记录…")
            } else if (state.step == TransferStep.Draft) {
                KitTextField(value = name, onValueChange = { name = it }, label = "收款用户名", readOnly = state.lockedName != null, enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth())
                KitTextField(value = amount, onValueChange = { amount = it }, label = "总扣款积分（至少 2）", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth())
                KitTextField(value = memo, onValueChange = { memo = it }, label = "备注（可选，最多 128 字）", enabled = !busy, modifier = Modifier.fillMaxWidth())
            } else {
                Text("付款账号：${state.payer}")
                Text("收款人：@${state.recipient}（${state.recipientId}）")
                Text("总扣款：${state.amount} 积分（含手续费）")
                if (state.step == TransferStep.Receipt) {
                    Text("主款到账 ${state.received} 积分 · 手续费 ${state.fee} 积分")
                    Text("转账编号：${state.receiptId}")
                    if (state.mismatched) Text("回执收款 UID 与确认时不符，请保留编号并联系社区核对。",color=MaterialTheme.colorScheme.error)
                }
                state.memo?.takeIf(String::isNotBlank)?.let { Text("备注：$it") }
                state.key?.let { Text("操作编号：$it",style=MaterialTheme.typography.bodySmall) }
                when {
                    reviewRemoval -> Text("仅在已另行核实到账或未扣款后移除。移除不会撤销扣款，也无法再用本机原操作编号核对。")
                    state.step == TransferStep.Recover -> {
                        Text("本次结果未知。只会使用原操作编号及原请求核对；若先前未成功，确认后仍可能扣款。不要另建转账。")
                        KitTextAction("我已另行对账",{ reviewRemoval = true },enabled=!busy)
                    }
                    state.step == TransferStep.Confirm -> Text("确认后将按收款用户名扣款。普通手续费为总额的 1% 向下取整、至少 1 分；减免及到账额以服务回执为准。")
                }
            }
            state.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        }
    }
}
