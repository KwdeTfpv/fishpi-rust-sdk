package dev.fishpi.mobile.ui.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.data.SecurityDevice
import dev.fishpi.mobile.domain.account.AccountSecurityController
import dev.fishpi.mobile.domain.account.AccountSecurityState
import dev.fishpi.mobile.ui.auth.StatusText
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitActionRow
import dev.fishpi.mobile.ui.kit.KitBadge
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitIconTile
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitSwitchRow
import dev.fishpi.mobile.ui.kit.KitTextAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import dev.fishpi.mobile.ui.preferences.PrefSection
import dev.fishpi.mobile.ui.preferences.PreferencePage
import java.text.DateFormat
import java.util.Date

@Composable
internal fun AccountSecurityRoute(handle: Long, onBack: () -> Unit) {
    val controller = remember(handle) { AccountSecurityController(handle) }
    val state by controller.state.collectAsState()
    var pane by remember(controller) { mutableStateOf("overview") }
    var removing by remember(controller) { mutableStateOf<SecurityDevice?>(null) }
    LaunchedEffect(controller) { controller.refresh() }
    DisposableEffect(controller) { onDispose { controller.close() } }
    fun leaveMfa() {
        controller.leaveMfa()
        pane = "overview"
    }
    LaunchedEffect(state.enable.uncertain, state.disable.uncertain) {
        if (state.enable.uncertain || state.disable.uncertain) leaveMfa()
    }
    when (pane) {
        "email" -> EmailChangePane(controller, state, { pane = "overview" })
        "password" -> PasswordChangePane(controller, state, { pane = "overview" })
        "enable" -> MfaEnablePane(controller, state, ::leaveMfa)
        "disable" -> MfaDisablePane(controller, state, ::leaveMfa)
        else -> {
            SecurityOverview(
                state = state,
                open = { next ->
                    if (next == "email" && state.email.changed) controller.resetEmail()
                    pane = next
                },
                remove = { removing = it },
                reloadDevices = controller::loadDevices,
                reloadMfa = controller::loadMfa,
                onBack = onBack,
            )
            removing?.let { device ->
                KitDialog(
                    onDismissRequest = { removing = null },
                    title = "移除「${device.label.ifBlank { "未命名设备" }}」？",
                    confirmLabel = "移除",
                    onConfirm = { removing = null; controller.revokeDevice(device.id) },
                ) {
                    Text("移除后该设备需要重新登录才能继续使用。当前设备不能移除。", color = Kit.colors.muted)
                }
            }
        }
    }
}

@Composable
private fun SecurityOverview(
    state: AccountSecurityState,
    open: (String) -> Unit,
    remove: (SecurityDevice) -> Unit,
    reloadDevices: () -> Unit,
    reloadMfa: () -> Unit,
    onBack: () -> Unit,
) {
    PreferencePage("账号与安全", onBack) {
        item {
            PrefSection("登录邮箱") {
                KitActionRow(
                    KitIcons.AlternateEmail,
                    "更换绑定邮箱",
                    "先向新邮箱发送验证码，确认后生效",
                    { open("email") },
                    showDivider = false,
                )
            }
        }
        item {
            PrefSection("登录密码") {
                KitActionRow(
                    KitIcons.Edit,
                    "修改登录密码",
                    "需要当前密码，已开启两步验证时还需动态验证码",
                    { open("password") },
                    showDivider = false,
                )
            }
        }
        item {
            PrefSection("两步验证") {
                KitSwitchRow(
                    Icons.Rounded.Lock,
                    "两步验证",
                    state.mfaEnabled == true,
                    { checked -> open(if (checked) "enable" else "disable") },
                    detail = mfaDetail(state),
                    enabled = state.mfaEnabled != null && !state.mfaLoading,
                    showDivider = false,
                )
                if (state.mfaEnabled == null && !state.mfaLoading && !state.mfaChanging) {
                    KitTextAction("重新读取状态", reloadMfa, compact = true)
                }
                StatusText(state.mfaNotice, false)
                StatusText(state.mfaError)
            }
        }
        item {
            PrefSection("登录设备") {
                DeviceSection(state, remove, reloadDevices)
            }
        }
    }
}

@Composable
private fun DeviceSection(state: AccountSecurityState, remove: (SecurityDevice) -> Unit, reload: () -> Unit) {
    when {
        (state.devicesLoading || !state.devicesLoaded) && state.devices.isEmpty() ->
            Text("正在读取登录设备…", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
        state.devices.isEmpty() && state.devicesError != null ->
            KitEmpty("无法读取登录设备", state.devicesError, "重试", reload)
        state.devices.isEmpty() && state.devicesLoaded ->
            KitEmpty("暂无其他登录设备", "网页端或其他设备登录后会显示在这里", "刷新设备列表", reload)
        else -> state.devices.forEachIndexed { index, device ->
            DeviceRow(device, state.revoking, { remove(device) }, index < state.devices.lastIndex)
        }
    }
    if (state.devices.isNotEmpty()) {
        KitTextAction(if (state.devicesLoading) "正在刷新…" else "刷新设备列表", reload, enabled = !state.devicesLoading && state.revoking == null, compact = true)
        StatusText(state.devicesError)
    }
    StatusText(state.devicesNotice, false)
}

@Composable
private fun DeviceRow(device: SecurityDevice, revoking: String?, remove: () -> Unit, divider: Boolean) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
    ) {
        KitIconTile(
            icon = if (device.current) KitIcons.AccountCircle else KitIcons.Globe,
            tint = if (device.current) Kit.colors.success else Kit.colors.accent,
            size = 40.dp,
            shape = RoundedCornerShape(12.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                Text(
                    device.label.ifBlank { "未命名设备" },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = Kit.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (device.current) KitBadge("当前设备")
            }
            Text(deviceTime(device), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        }
        if (!device.current) {
            KitTextAction(if (revoking == device.id) "移除中…" else "移除", remove, enabled = revoking == null, compact = true)
        }
    }
    if (divider) KitHairline(Modifier.padding(start = 50.dp))
}

private fun mfaDetail(state: AccountSecurityState): String = when {
    state.mfaEnabled == true -> "已开启 · 登录时需要验证器生成的 6 位动态码"
    state.mfaEnabled == false -> "未开启 · 开启后登录需要动态验证码"
    state.mfaChanging -> "正在提交变更，请稍候…"
    state.mfaLoading -> "正在读取状态…"
    else -> "状态暂时无法读取"
}

private fun deviceTime(device: SecurityDevice): String {
    if (device.lastActiveAt <= 0L) return if (device.current) "当前设备 · 最近活跃时间未知" else "最近活跃时间未知"
    val millis = if (device.lastActiveAt in 1..9_999_999_999L) device.lastActiveAt * 1000 else device.lastActiveAt
    val text = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))
    return if (device.current) "当前设备 · 最近活跃 $text" else "最近活跃 $text"
}
