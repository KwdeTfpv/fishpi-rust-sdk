package dev.fishpi.mobile.compat.content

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
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitCheckRow
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitInlineLoading
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitTextField
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
internal fun ReportDialog(
    handle: Long,
    targetType: Int,
    targetId: String,
    targetTitle: String,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val reporting = remember(handle) { Reporting(handle) }
    var reasons by remember { mutableStateOf<List<ReportReason>?>(null) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var memo by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reporting, targetType) {
        runCatching { reporting.options().firstOrNull { it.type == targetType }?.reasons.orEmpty() }
            .onSuccess { reasons = it }
            .onFailure { error = it.message ?: "无法读取举报选项" }
    }

    KitDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = "举报$targetTitle",
        confirmLabel = if (busy) "提交中…" else "提交举报",
        confirmEnabled = selected != null && !busy && reasons != null,
        onConfirm = {
            val reason = selected
            if (reason != null && !busy) {
                busy = true
                error = null
                scope.launch {
                    runCatching { reporting.submit(UUID.randomUUID().toString(), targetType, targetId, reason, memo) }
                        .onSuccess {
                            FishPiNotifier.success("举报已提交")
                            busy = false
                            onDismiss()
                        }
                        .onFailure {
                            error = it.message ?: "举报提交失败"
                            busy = false
                        }
                }
            }
        },
    ) {
        val list = reasons
        when {
            list == null && error == null -> KitSkeletonList(rows = 3)
            list.isNullOrEmpty() -> Text(
                error ?: "暂无可用的举报理由",
                style = MaterialTheme.typography.bodySmall,
                color = Kit.colors.muted,
            )
            else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                list.forEach { reason ->
                    KitCheckRow(
                        checked = selected == reason.reason,
                        onCheckedChange = { if (it) selected = reason.reason },
                        label = reason.label,
                    )
                }
                KitTextField(
                    value = memo,
                    onValueChange = { memo = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = "补充说明",
                    placeholder = "可选，最多 10240 字",
                    singleLine = false,
                    minLines = 3,
                    maxLines = 6,
                )
            }
        }
        error?.takeIf { reasons != null }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Kit.colors.danger)
        }
    }
}
