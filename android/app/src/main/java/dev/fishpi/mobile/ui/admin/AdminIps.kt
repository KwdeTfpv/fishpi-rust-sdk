package dev.fishpi.mobile.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.fishpi.mobile.data.AdminAccount
import dev.fishpi.mobile.data.AdminIpSummary
import dev.fishpi.mobile.domain.command.CommandKeyStore
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitButton
import dev.fishpi.mobile.ui.kit.KitCard
import dev.fishpi.mobile.ui.kit.KitCheckRow
import dev.fishpi.mobile.ui.kit.KitConfirmDialog
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitErrorCard
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitInlineLoading
import dev.fishpi.mobile.ui.kit.KitPageCrossfade
import dev.fishpi.mobile.ui.kit.KitSectionHeader
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitTextField
import dev.fishpi.mobile.ui.kit.KitTopBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun AdminIps(account: AdminAccount, keys: CommandKeyStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var summary by remember { mutableStateOf<AdminIpSummary?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var addresses by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Boolean?>(null) }
    var editingThreshold by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            summary = account.ipSummary()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "防火墙状态读取失败"
        } finally {
            loading = false
        }
    }

    fun toggle(which: Int, value: Boolean) {
        val current = summary ?: return
        val parts = listOf("switch", which.toString(), value.toString())
        val key = keys.key(parts)
        busy = "正在提交开关"
        scope.launch {
            try {
                val receipt = account.switches(
                    key = key,
                    firewall = if (which == 0) value else current.firewallEnabled,
                    verification = if (which == 1) value else current.verificationEnabled,
                    captcha = if (which == 2) value else current.firstVisitCaptchaEnabled,
                    threshold = current.threshold,
                )
                keys.clear(parts, key)
                awaitTask(account, receipt.taskId)
                reload++
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "开关提交失败"
            } finally {
                busy = null
            }
        }
    }

    fun changeThreshold(value: Long) {
        val current = summary ?: return
        val parts = listOf("threshold", value.toString())
        val key = keys.key(parts)
        busy = "正在提交阈值"
        scope.launch {
            try {
                val receipt = account.switches(
                    key = key,
                    firewall = current.firewallEnabled,
                    verification = current.verificationEnabled,
                    captcha = current.firstVisitCaptchaEnabled,
                    threshold = value,
                )
                keys.clear(parts, key)
                awaitTask(account, receipt.taskId)
                reload++
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "阈值提交失败"
            } finally {
                busy = null
            }
        }
    }

    fun changeAddresses(ban: Boolean) {
        val value = addresses.trim()
        if (value.isEmpty()) {
            error = "请填写 IP 地址"
            return
        }
        val parts = listOf("ips", if (ban) "ban" else "unban", value)
        val key = keys.key(parts)
        busy = if (ban) "正在提交封禁" else "正在提交解封"
        scope.launch {
            try {
                val receipt = account.ipChange(key, if (ban) "ban" else "unban", value)
                keys.clear(parts, key)
                awaitTask(account, receipt.taskId)
                addresses = ""
                reload++
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "IP 操作失败"
            } finally {
                busy = null
            }
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        KitTopBar("IP 防火墙", onBack = onBack, actions = {
            KitIconAction(KitIcons.Refresh, "刷新", { reload++ }, enabled = !loading && busy == null)
        })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            KitPageCrossfade(loading && summary == null && error == null, "正在读取防火墙状态") {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(Kit.sizes.page),
                    verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
                ) {
                    error?.let { message ->
                        item(key = "error") { KitErrorCard("IP 防火墙", message, onRetry = { reload++ }) }
                    }
                    summary?.let { state ->
                        item(key = "switches") {
                            KitCard {
                                KitSectionHeader("临时开关")
                                KitCheckRow(
                                    checked = state.firewallEnabled,
                                    onCheckedChange = { toggle(0, it) },
                                    label = "防火墙总开关",
                                    enabled = busy == null,
                                )
                                KitCheckRow(
                                    checked = state.verificationEnabled,
                                    onCheckedChange = { toggle(1, it) },
                                    label = "访问验证",
                                    enabled = busy == null,
                                )
                                KitCheckRow(
                                    checked = state.firstVisitCaptchaEnabled,
                                    onCheckedChange = { toggle(2, it) },
                                    label = "首次访问验证码",
                                    enabled = busy == null,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "触发阈值 ${state.threshold}（默认 ${state.defaultThreshold}）",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Kit.colors.muted,
                                        modifier = Modifier.weight(1f),
                                    )
                                    KitTextAction("修改", { editingThreshold = true }, compact = true)
                                }
                            }
                        }
                        item(key = "addresses") {
                            KitCard {
                                KitSectionHeader("批量封禁 / 解封")
                                KitTextField(
                                    addresses,
                                    { addresses = it },
                                    label = "IP 地址（逗号、空格或换行分隔，最多 500 个）",
                                    singleLine = false,
                                    minLines = 3,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                                    KitButton("封禁", { confirm = true }, prominent = false)
                                    KitButton("解封", { confirm = false }, prominent = false)
                                }
                            }
                        }
                    }
                }
            }
            if (busy != null) {
                Box(
                    Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(KitSpacing.md),
                    contentAlignment = Alignment.Center,
                ) {
                    KitInlineLoading(busy ?: "")
                }
            }
        }
    }

    confirm?.let { ban ->
        KitConfirmDialog(
            title = if (ban) "封禁地址" else "解封地址",
            text = addresses.trim(),
            confirmLabel = if (ban) "封禁" else "解封",
            onDismissRequest = { confirm = null },
            onConfirm = {
                confirm = null
                changeAddresses(ban)
            },
        )
    }

    if (editingThreshold) {
        ThresholdDialog(
            current = summary?.threshold ?: 0,
            onDismiss = { editingThreshold = false },
            onSave = {
                editingThreshold = false
                changeThreshold(it)
            },
        )
    }
}

private suspend fun awaitTask(account: AdminAccount, taskId: String?): String {
    if (taskId.isNullOrBlank()) return "accepted"
    var status = "queued"
    repeat(40) {
        val task = account.task(taskId)
        status = task.status
        if (status != "queued" && status != "running") {
            if (status == "failed" || status == "partial") {
                throw IllegalStateException(task.error ?: "任务执行失败")
            }
            return status
        }
        delay(1_000)
    }
    return status
}

@Composable
private fun ThresholdDialog(current: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var value by remember { mutableStateOf(current.toString()) }
    var invalid by remember { mutableStateOf(false) }

    KitDialog(
        onDismissRequest = onDismiss,
        title = "修改触发阈值",
        confirmLabel = "保存",
        onConfirm = {
            val parsed = value.trim().toLongOrNull()
            if (parsed == null || parsed <= 0) {
                invalid = true
            } else {
                onSave(parsed)
            }
        },
    ) {
        KitTextField(value, { value = it; invalid = false }, label = "阈值（必须大于 0）", singleLine = true)
        if (invalid) {
            Text("请输入大于 0 的数字", style = MaterialTheme.typography.bodySmall, color = Kit.colors.danger)
        }
        Spacer(Modifier.width(KitSpacing.xs))
    }
}
