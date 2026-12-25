package dev.fishpi.mobile.compat.content

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.data.ReportReason
import dev.fishpi.mobile.data.Reporting
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalContext
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitCheckRow
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ReportDialog(
    handle: Long,
    targetType: Int,
    targetId: String,
    targetTitle: String,
    onDismiss: () -> Unit,
) = key(handle, targetType, targetId) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    val reporting = remember(handle) { Reporting(handle, context) }
    var reload by remember { mutableStateOf(0) }
    var reasons by remember { mutableStateOf<List<ReportReason>?>(null) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var memo by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reporting, targetType, reload) {
        error = null
        reasons = null
        runCatching { reporting.options().firstOrNull { it.type == targetType }?.reasons.orEmpty() }
            .onSuccess { reasons = it }
            .onFailure { error = it.message ?: "无法读取举报选项" }
    }

    KitDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = "举报$targetTitle",
        confirmLabel = if (busy) "提交中…" else "提交举报",
        confirmEnabled = !busy && reasons?.any { it.reason == selected } == true && memo.trim().length <= 10240,
        onConfirm = {
            val reason = selected
            if (reason != null && !busy) {
                busy = true
                error = null
                val note = memo
                scope.launch {
                    runCatching { reporting.submit(targetType, targetId, reason, note) }
                        .onSuccess {
                            FishPiNotifier.success("举报已提交")
                            busy = false
                            onDismiss()
                        }
                        .onFailure {
                            if (it is CancellationException) throw it
                            val failure = it as? AccountFailure
                            error = when {
                                failure?.kind == "expired" || failure?.status == 401 -> "会话已失效，请重新登录"
                                failure?.status == 403 -> "此账号无权举报该内容"
                                failure?.status == 429 -> failure.retryAfter?.let { seconds -> "请在 $seconds 秒后再提交" } ?: "提交过于频繁，请稍后重试"
                                failure?.kind == "invalid" || failure?.status in listOf(400, 404, 422) -> "请核对举报对象、理由和说明后重试"
                                it is IllegalStateException -> it.message ?: "无法保存举报请求，未提交"
                                else -> "未能确认举报结果。保持理由和说明不变重新提交，将复用原请求。"
                            }
                            busy = false
                        }
                }
            }
        },
    ) {
        val list = reasons
        when {
            list == null && error == null -> KitSkeletonList(rows = 3)
            list.isNullOrEmpty() -> Column {
                Text(error ?: "暂无可用的举报理由", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                KitTextAction("重新加载", { reload++ })
            }
            else -> Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                list.forEach { reason ->
                    KitCheckRow(
                        checked = selected == reason.reason,
                        onCheckedChange = { if (it && !busy) { selected = reason.reason; error = null } },
                        label = reason.label,
                    )
                }
                KitTextField(
                    value = memo,
                    onValueChange = { if (!busy) { memo = it; error = null } },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    label = "补充说明",
                    placeholder = "可选，最多 10240 字",
                    singleLine = false,
                    minLines = 3,
                    maxLines = 6,
                )
            }
        }
        if (memo.trim().length > 10240) Text("补充说明超过 10240 字限制", color = Kit.colors.danger)
        error?.takeIf { reasons != null }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Kit.colors.danger)
        }
    }
}
