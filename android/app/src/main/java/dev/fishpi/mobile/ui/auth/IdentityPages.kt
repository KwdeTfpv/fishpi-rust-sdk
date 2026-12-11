package dev.fishpi.mobile.ui.auth

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.SubcomposeAsyncImage
import dev.fishpi.mobile.rememberFishPiImageLoader
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.domain.session.AccountChoice
import dev.fishpi.mobile.domain.session.Identity
import dev.fishpi.mobile.ui.kit.*

internal val LocalIdentity = staticCompositionLocalOf<Identity> { error("缺少账号上下文") }

@Composable
internal fun IdentityFrame(title: String, back: (() -> Unit)?, busy: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    KitSurface(Modifier.fillMaxSize(), color = Kit.colors.bg, contentColor = Kit.colors.onBg) {
        KitPageColumn {
            if (back != null) KitTopBar(title, back)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .padding(horizontal = Kit.sizes.page, vertical = if (back == null) 28.dp else Kit.sizes.page),
                verticalArrangement = Arrangement.spacedBy(if (back == null) 20.dp else Kit.sizes.section),
                content = content,
            )
        }
    }
}

@Composable
internal fun IdentityHeading(kicker: String, title: String, description: String = "") {
    Text(kicker, style = MaterialTheme.typography.labelLarge, color = Kit.colors.muted)
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
}

@Composable
internal fun Field(label: String, value: String, change: (String) -> Unit, enabled: Boolean, type: KeyboardType = KeyboardType.Text) {
    val secret = type == KeyboardType.Password || type == KeyboardType.NumberPassword
    var revealed by remember { mutableStateOf(false) }
    KitTextField(value, change, Modifier.fillMaxWidth(), enabled = enabled, label = label, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (secret && !revealed) PasswordVisualTransformation() else VisualTransformation.None)
    if (secret) KitTextAction(if (revealed) "隐藏密码" else "显示密码", { revealed = !revealed }, compact = true)
}

@Composable
internal fun StatusText(text: String?, error: Boolean = true) {
    if (!text.isNullOrBlank()) Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = if (error) MaterialTheme.colorScheme.error else Kit.colors.link)
}

@Composable
private fun CredentialFields(initial: String, button: String, onSubmit: (String, String, String) -> Unit) {
    val identity = LocalIdentity.current
    var name by remember(initial) { mutableStateOf(initial) }
    var password by remember { mutableStateOf("") }
    var mfa by remember { mutableStateOf("") }
    val enabled = !identity.busy
    Field("用户名或邮箱", name, { name = it; identity.credentialsChanged() }, enabled)
    Field("密码", password, { password = it; identity.credentialsChanged() }, enabled, KeyboardType.Password)
    Field("MFA 动态验证码（可选）", mfa, { mfa = it.trim(); identity.clearMessage() }, enabled, KeyboardType.NumberPassword)
    KitButton(if (identity.busy) "正在核验…" else button, { onSubmit(name.trim(), password, mfa.trim()) }, Modifier.fillMaxWidth(), enabled && name.isNotBlank() && password.isNotBlank())
}

@Composable
private fun AccountAvatar(row: AccountChoice) {
    val fallback: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
            Text(row.name.take(1), style = MaterialTheme.typography.titleMedium)
        }
    }
    KitSurface(Modifier.size(KitSpacing.touch), shape = CircleShape, color = Kit.colors.raised, contentColor = Kit.colors.onRaised) {
        if (row.avatar.isBlank()) fallback() else SubcomposeAsyncImage(model = row.avatar, contentDescription = null, modifier = Modifier.fillMaxSize().clip(CircleShape),
            imageLoader = rememberFishPiImageLoader(), contentScale = ContentScale.Crop, loading = { fallback() }, error = { fallback() })
    }
}

@Composable
private fun SavedAccounts(manage: Boolean, onRemove: (AccountChoice) -> Unit) {
    val identity = LocalIdentity.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        KitSectionHeader("本机保存的账号")
        if (identity.choices.isEmpty()) Text("尚无已保存账号", color = Kit.colors.muted)
        identity.choices.forEach { row ->
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), horizontalArrangement = Arrangement.spacedBy(KitSpacing.md), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                AccountAvatar(row)
                Column(Modifier.weight(1f)) {
                    Text(row.name, style = MaterialTheme.typography.bodyLarge)
                    if (row.handle.isNotBlank()) Text("@${row.handle}", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                }
                if (row.current) Text("当前", color = Kit.colors.link)
                else KitTextAction("登录", { identity.choose(row) }, enabled = !identity.busy, compact = true)
                if (manage && !row.current) KitTextAction("移除", { onRemove(row) }, enabled = !identity.busy, compact = true)
            }
            KitHairline(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun RemovePrompt(row: AccountChoice?, close: () -> Unit, remove: (AccountChoice) -> Unit) {
    if (row == null) return
    KitDialog(onDismissRequest = close, title = "从本机移除 ${row.name}？", confirmLabel = "移除账号", onConfirm = { close(); remove(row) }) {
        Text("将删除此账号在本机的快捷登录；不会注销社区账号或影响其他账号。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
    }
}

@Composable
internal fun LoginRoute() {
    val identity = LocalIdentity.current
    var pane by remember { mutableStateOf("login") }
    var initialName by remember { mutableStateOf("") }
    var completed by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<AccountChoice?>(null) }
    val toLogin: () -> Unit = { pane = "login" }
    val back: (() -> Unit)? = if (identity.adding) ({ identity.endAdd() }) else null
    when (pane) {
        "register" -> RegisterRoute(toLogin) { name -> initialName = name; pane = "login"; completed = true }
        "scan" -> LoginScanRoute(toLogin)
        else -> {
            BackHandler(back != null) { back?.invoke() }
            IdentityFrame(if (identity.adding) "添加或切换账号" else "账号登录", back, identity.busy) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    IdentityHeading(if (identity.adding) "添加账号 · 当前身份仍保留" else "摸鱼派社区", "登录摸鱼派", "使用账号密码，或扫描客户端登录码。")
                    if (completed) StatusText("注册成功，请使用新账号登录。", false)
                    StatusText(identity.error); StatusText(identity.notice, false)
                    CredentialFields(initialName, "登录", identity::login)
                    if (identity.canRetryStartup) KitButton("重试已保存凭据", identity::retryStartup, Modifier.fillMaxWidth(), !identity.busy, false)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Kit.sizes.item), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        KitTextAction("扫码登录", { identity.clearMessage(); pane = "scan" }, enabled = !identity.busy)
                        KitTextAction("注册账号", { identity.clearMessage(); completed = false; pane = "register" }, enabled = !identity.busy)
                    }
                }
                SavedAccounts(true) { removing = it }
            }
            RemovePrompt(removing, { removing = null }, identity::remove)
        }
    }
}

@Composable
internal fun AccountRoute(onBack: () -> Unit) {
    val identity = LocalIdentity.current
    var logout by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<AccountChoice?>(null) }
    val close: () -> Unit = { if (!identity.busy) onBack() }
    BackHandler(onBack = close)
    IdentityFrame("账号管理", close, identity.busy) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            IdentityHeading("当前账号", identity.ownerName, "@${identity.ownerHandle}")
            StatusText(identity.error); StatusText(identity.notice, false)
        }
        SavedAccounts(true) { removing = it }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            KitActionRow(KitIcons.PersonAdd, "添加账号", "登录另一个账号并保留当前账号", identity::beginAdd, enabled = !identity.busy)
            KitActionRow(KitIcons.Logout, "退出当前账号", "断开实时连接并删除本机保存", { logout = true }, enabled = !identity.busy, danger = true, showDivider = false)
        }
    }
    RemovePrompt(removing, { removing = null }, identity::remove)
    if (logout) KitDialog(onDismissRequest = { logout = false }, title = "退出 @${identity.ownerHandle}？", confirmLabel = "确认退出", onConfirm = { logout = false; identity.logout() }) {
        Text("将断开此账号的实时连接，并删除本机保存的此账号。其他账号仍会保留。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
    }
}

