package dev.fishpi.mobile.ui.auth

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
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
import dev.fishpi.mobile.BuildConfig
import dev.fishpi.mobile.R
import dev.fishpi.mobile.domain.session.AccountChoice
import dev.fishpi.mobile.domain.session.Identity
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.preferences.PrefSection

internal val LocalIdentity = staticCompositionLocalOf<Identity> { error("缺少账号上下文") }

@Composable
internal fun IdentityFrame(title: String, back: (() -> Unit)?, busy: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    KitSurface(Modifier.fillMaxSize(), color = Kit.pageBackground, contentColor = Kit.colors.onBg) {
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
    var revealed by remember { mutableStateOf(false) }
    val enabled = !identity.busy
    KitTextField(name, { name = it; identity.credentialsChanged() }, Modifier.fillMaxWidth(), label = "用户名或邮箱", enabled = enabled, singleLine = true)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("密码", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, fontWeight = FontWeight.Medium)
            KitTextAction(if (revealed) "隐藏" else "显示", { revealed = !revealed }, enabled = enabled, compact = true)
        }
        KitTextField(password, { password = it; identity.credentialsChanged() }, Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation())
    }
    KitTextField(mfa, { mfa = it.trim(); identity.clearMessage() }, Modifier.fillMaxWidth(), label = "两步验证码",
        placeholder = "未开启两步验证可留空", enabled = enabled, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        visualTransformation = PasswordVisualTransformation())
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
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        KitSectionHeader("本机保存的账号")
        if (identity.choices.isEmpty()) Text("尚无已保存账号", color = Kit.colors.muted)
        else identity.choices.forEachIndexed { index, row ->
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = KitSpacing.xs), horizontalArrangement = Arrangement.spacedBy(KitSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                AccountAvatar(row)
                Column(Modifier.weight(1f)) {
                    Text(row.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    if (row.handle.isNotBlank()) Text("@${row.handle}", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                }
                if (row.current) KitBadge("当前", tint = Kit.colors.link)
                else KitTextAction("登录", { identity.choose(row) }, enabled = !identity.busy, compact = true)
                if (manage && !row.current) KitTextAction("移除", { onRemove(row) }, enabled = !identity.busy, compact = true)
            }
            if (index != identity.choices.lastIndex) KitHairline(startIndent = 56.dp)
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
        "scan" -> LoginScanRoute { if (identity.adding) identity.endAdd() else pane = "login" }
        else -> {
            BackHandler(back != null) { back?.invoke() }
            AuthBackdrop {
                Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
                    if (identity.adding) KitTopBar("添加账号", back)
                    Row(
                        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Kit.sizes.page),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                    ) {
                        KitIconAction(KitIcons.QrCodeScanner, "扫码登录本机", { identity.clearMessage(); pane = "scan" }, enabled = !identity.busy, tint = Kit.colors.muted)
                        KitIconAction(KitIcons.PersonAdd, "注册账号", { identity.clearMessage(); completed = false; pane = "register" }, enabled = !identity.busy, tint = Kit.colors.muted)
                    }
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(horizontal = Kit.sizes.page).padding(bottom = KitSpacing.xl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.height(36.dp))
                        Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Kit.colors.accent.copy(alpha = 0.18f), Color.Transparent)), CircleShape))
                            Box(
                                Modifier.size(68.dp).background(Kit.colors.soft.copy(alpha = 0.65f), CircleShape)
                                    .border(Kit.sizes.border, Kit.colors.outline.copy(alpha = 0.50f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(R.drawable.ic_fishpi_logo), contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(38.dp))
                            }
                        }
                        Spacer(Modifier.height(KitSpacing.md))
                        Text("摸鱼派", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(32.dp))
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                            if (completed) AuthNotice("注册成功，请使用新账号登录。", false)
                            AuthNotice(identity.error, true)
                            AuthNotice(identity.notice, false)
                            CredentialFields(initialName, "登录", identity::login)
                            if (identity.canRetryStartup) KitButton("重试已保存凭据", identity::retryStartup, Modifier.fillMaxWidth(), !identity.busy, false)
                        }
                        if (identity.choices.isNotEmpty()) {
                            Spacer(Modifier.height(KitSpacing.xl))
                            SavedAccounts(true) { removing = it }
                        }
                        Spacer(Modifier.height(KitSpacing.xl))
                        Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                    }
                }
            }
            RemovePrompt(removing, { removing = null }, identity::remove)
        }
    }
}

@Composable
internal fun AccountRoute(onBack: () -> Unit) {
    val identity = LocalIdentity.current
    var removing by remember { mutableStateOf<AccountChoice?>(null) }
    val close: () -> Unit = { if (!identity.busy) onBack() }
    BackHandler(onBack = close)
    IdentityFrame("账号管理", close, identity.busy) {
        StatusText(identity.error); StatusText(identity.notice, false)
        if (identity.choices.isNotEmpty()) {
            PrefSection("本机账号") {
                identity.choices.forEachIndexed { index, row ->
                    AccountManageRow(row) { removing = it }
                    if (index != identity.choices.lastIndex) KitHairline(startIndent = 56.dp)
                }
            }
        }
        PrefSection("账号操作") {
            KitActionRow(KitIcons.PersonAdd, "添加账号", "登录另一个账号并保留当前账号", identity::beginAdd, enabled = !identity.busy, showDivider = false)
        }
    }
    RemovePrompt(removing, { removing = null }, identity::remove)
}

@Composable
private fun AccountManageRow(row: AccountChoice, remove: (AccountChoice) -> Unit) {
    val identity = LocalIdentity.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
    ) {
        AccountAvatar(row)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(row.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (row.handle.isNotBlank()) Text("@${row.handle}", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        }
        if (row.current) {
            KitBadge("当前", tint = Kit.colors.accent)
        } else {
            KitTextAction("登录", { identity.choose(row) }, enabled = !identity.busy, compact = true)
            KitTextAction("移除", { remove(row) }, enabled = !identity.busy, compact = true)
        }
    }
}

