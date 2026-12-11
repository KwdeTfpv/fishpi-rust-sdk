package dev.fishpi.mobile.ui.security

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.data.MfaPreparation
import dev.fishpi.mobile.domain.account.AccountSecurityController
import dev.fishpi.mobile.domain.account.AccountSecurityState
import dev.fishpi.mobile.ui.auth.CaptchaResultDialog
import dev.fishpi.mobile.ui.auth.Field
import dev.fishpi.mobile.ui.auth.StatusText
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitButton
import dev.fishpi.mobile.ui.kit.KitIconTile
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitPanel
import dev.fishpi.mobile.ui.kit.KitSectionHeader
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.preferences.PreferencePage
import dev.fishpi.mobile.ui.preferences.PrefSection
import kotlinx.coroutines.delay

@Composable
internal fun EmailChangePane(controller: AccountSecurityController, state: AccountSecurityState, onBack: () -> Unit) {
    val email = state.email
    if (email.changed) {
        PreferencePage("更换绑定邮箱", onBack) {
            item {
                SuccessPanel(
                    "邮箱已更新",
                    "新邮箱为 ${email.target.orEmpty()}。下次登录请使用新邮箱，原邮箱地址不再用于登录。",
                    "完成",
                ) { controller.resetEmail(); onBack() }
            }
        }
        return
    }
    var address by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var totp by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var captcha by remember { mutableStateOf(false) }
    val busy = email.sending || email.confirming
    val waiting = email.target != null
    if (captcha) {
        CaptchaResultDialog({ captcha = false }) { value, _ ->
            captcha = false
            controller.sendEmailCode(address, password, totp, value)
        }
    }
    PreferencePage("更换绑定邮箱", onBack) {
        item {
        PrefSection(if (waiting) "接收验证码的新邮箱" else "填写新邮箱并验证身份") {
                Field("新邮箱地址", address, { address = it.trim(); controller.resetEmail() }, !busy && !waiting, KeyboardType.Email)
                Field("当前密码", password, { password = it }, !busy && !waiting, KeyboardType.Password)
                Field("动态验证码（已开启两步验证时填写）", totp, { totp = it.trim() }, !busy && !waiting, KeyboardType.NumberPassword)
                if (!waiting) {
                    StatusText(email.error)
                    KitButton(
                        if (email.sending) "正在发送验证码…" else "发送验证码",
                        {
                            controller.resetEmail()
                            captcha = true
                        },
                        Modifier.fillMaxWidth(),
                        !busy && address.contains("@") && password.isNotEmpty(),
                    )
                }
            }
        }
        if (waiting) {
            item {
        PrefSection("输入邮箱收到的验证码") {
                    Text(
                        "验证码已发送至 ${email.target}，请在有效期内完成确认。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kit.colors.muted,
                    )
                    VerificationCountdown(email.deadline)
                    Field("邮箱验证码", code, { code = it.trim() }, !busy, KeyboardType.NumberPassword)
                    StatusText(email.error)
                    StatusText(email.notice, false)
                    if (email.uncertain) {
                        Text(
                            "上次确认的结果尚未确认。请退出并重新登录，确认登录邮箱是否已更新后再决定是否重试，避免重复提交。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Kit.colors.muted,
                        )
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { KitTextAction("返回账号与安全", onBack, compact = true) }
                    } else {
                        KitButton(
                            if (email.confirming) "正在确认…" else "确认更换邮箱",
                            { controller.confirmEmail(address, password, totp, code) },
                            Modifier.fillMaxWidth(),
                            !busy && code.length == 6,
                        )
                        KitTextAction("重新发送验证码", { captcha = true }, enabled = !busy)
                        KitTextAction("返回修改邮箱", controller::resetEmail, enabled = !busy)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PasswordChangePane(controller: AccountSecurityController, state: AccountSecurityState, onBack: () -> Unit) {
    val password = state.password
    if (password.changed) {
        PreferencePage("修改登录密码", onBack) {
            item {
                SuccessPanel(
                    "密码已更新",
                    "下次登录请使用新密码。其他设备上已保存的登录可能因此失效，需要重新登录。",
                    "完成",
                ) { controller.resetPassword(); onBack() }
            }
        }
        return
    }
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var totp by remember { mutableStateOf("") }
    var local by remember { mutableStateOf<String?>(null) }
    PreferencePage("修改登录密码", onBack) {
        item {
        PrefSection("设置新密码") {
                Field("当前密码", current, { current = it; local = null }, !password.busy, KeyboardType.Password)
                Field("新密码", next, { next = it; local = null }, !password.busy, KeyboardType.Password)
                Field("确认新密码", confirm, { confirm = it; local = null }, !password.busy, KeyboardType.Password)
                Field("动态验证码（已开启两步验证时填写）", totp, { totp = it.trim() }, !password.busy, KeyboardType.NumberPassword)
                StatusText(local ?: password.error)
                if (password.uncertain) {
                    Text(
                        "上次提交的结果尚未确认。请退出登录后用新密码尝试登录以核对，避免重复修改。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kit.colors.muted,
                    )
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { KitTextAction("返回账号与安全", onBack, compact = true) }
                } else {
                    KitButton(
                        if (password.busy) "正在更新…" else "更新密码",
                        {
                            local = when {
                                next.isEmpty() -> "请输入新密码"
                                next != confirm -> "两次输入的新密码不一致"
                                else -> null
                            }
                            if (local == null) controller.changePassword(current, totp, next)
                        },
                        Modifier.fillMaxWidth(),
                        !password.busy && current.isNotEmpty() && next.isNotEmpty() && confirm.isNotEmpty(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MfaEnablePane(controller: AccountSecurityController, state: AccountSecurityState, onBack: () -> Unit) {
    val enable = state.enable
    if (enable.enabled) {
        PreferencePage("开启两步验证", onBack) {
            item {
                SuccessPanel(
                    "两步验证已开启",
                    "之后登录、更换邮箱与修改密码都需要输入验证器生成的 6 位动态码。请妥善保存验证器中的密钥。",
                    "完成",
                ) { controller.resetEnable(); onBack() }
            }
        }
        return
    }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val context = LocalContext.current
    val preparation = enable.preparation
    PreferencePage("开启两步验证", onBack) {
        item {
        PrefSection("第一步 · 确认当前密码") {
                Text(
                    "开启后登录需要验证器生成的动态码。请先输入当前密码，获取验证器绑定密钥。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Kit.colors.muted,
                )
                Field("当前密码", password, { password = it }, !enable.busy && preparation == null, KeyboardType.Password)
                if (preparation == null) {
                    StatusText(enable.error)
                    KitButton(
                        if (enable.busy) "正在验证…" else "获取验证器密钥",
                        { controller.prepareMfa(password) },
                        Modifier.fillMaxWidth(),
                        !enable.busy && password.isNotEmpty(),
                    )
                }
            }
        }
        if (preparation != null) {
            item {
        PrefSection("第二步 · 绑定验证器") {
                    Text(
                        "用验证器扫描二维码，或手动输入下方密钥。密钥只在此处显示，请勿分享给他人。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kit.colors.muted,
                    )
                    AuthenticatorQr(preparation.otpauthUri)
                    Text("手动密钥", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                    Text(
                        preparation.secret,
                        style = MaterialTheme.typography.bodyLarge,
                        fontFamily = FontFamily.Monospace,
                        color = Kit.colors.text,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        KitButton("复制密钥", { copySecret(context, preparation.secret) }, Modifier.weight(1f), prominent = false)
                        KitButton("打开验证器", { openAuthenticator(context, preparation.otpauthUri) }, Modifier.weight(1f), prominent = false)
                    }
                    PreparationExpiry(preparation, controller::resetEnable)
                }
            }
            item {
        PrefSection("第三步 · 输入动态验证码") {
                    Field("6 位动态验证码", code, { code = it.trim() }, !enable.busy, KeyboardType.NumberPassword)
                    StatusText(enable.error)
                    KitButton(
                        if (enable.busy) "正在开启…" else "开启两步验证",
                        { controller.enableMfa(password, code) },
                        Modifier.fillMaxWidth(),
                        !enable.busy && code.length == 6 && password.isNotEmpty(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MfaDisablePane(controller: AccountSecurityController, state: AccountSecurityState, onBack: () -> Unit) {
    val disable = state.disable
    if (disable.disabled) {
        PreferencePage("关闭两步验证", onBack) {
            item {
                SuccessPanel(
                    "两步验证已关闭",
                    "之后登录只需账号与密码。建议在方便时重新开启，以保护账号安全。",
                    "完成",
                ) { controller.resetDisable(); onBack() }
            }
        }
        return
    }
    var password by remember { mutableStateOf("") }
    var totp by remember { mutableStateOf("") }
    PreferencePage("关闭两步验证", onBack) {
        item {
        PrefSection("确认关闭") {
                Text(
                    "关闭后登录只需密码，账号安全性会降低。请输入当前密码与验证器当前显示的 6 位动态码。验证器丢失时将无法在此关闭两步验证。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Kit.colors.muted,
                )
                Field("当前密码", password, { password = it }, !disable.busy, KeyboardType.Password)
                Field("6 位动态验证码", totp, { totp = it.trim() }, !disable.busy, KeyboardType.NumberPassword)
                StatusText(disable.error)
                if (disable.uncertain) {
                    Text(
                        "上次提交的结果尚未确认。可以返回后重新打开页面核对状态，或使用同一幂等键重新提交本次关闭。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kit.colors.muted,
                    )
                    KitButton(
                        if (disable.busy) "正在关闭…" else "重新提交关闭",
                        { controller.disableMfa(password, totp) },
                        Modifier.fillMaxWidth(),
                        !disable.busy && password.isNotEmpty() && totp.length == 6,
                    )
                    KitTextAction("返回并核对状态", onBack)
                } else {
                    KitButton(
                        if (disable.busy) "正在关闭…" else "关闭两步验证",
                        { controller.disableMfa(password, totp) },
                        Modifier.fillMaxWidth(),
                        !disable.busy && password.isNotEmpty() && totp.length == 6,
                    )
                }
            }
        }
    }
}

@Composable
private fun SuccessPanel(title: String, message: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        KitIconTile(KitIcons.CheckCircle, Kit.colors.success, size = 36.dp, shape = RoundedCornerShape(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
        KitButton(action, onAction, Modifier.fillMaxWidth())
    }
}

@Composable
private fun VerificationCountdown(deadline: Long) {
    var now by remember(deadline) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(deadline) {
        while (System.currentTimeMillis() < deadline) {
            now = System.currentTimeMillis()
            delay(1000)
        }
        now = System.currentTimeMillis()
    }
    val left = (deadline - now).coerceAtLeast(0)
    if (left <= 0) {
        StatusText("验证码已过期，请重新发送")
    } else {
        Text(
            "验证码剩余有效时间 ${left / 60000} 分 ${(left / 1000) % 60} 秒",
            style = MaterialTheme.typography.bodySmall,
            color = Kit.colors.muted,
        )
    }
}

@Composable
private fun PreparationExpiry(preparation: MfaPreparation, reset: () -> Unit) {
    var now by remember(preparation) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(preparation) {
        while (System.currentTimeMillis() < preparation.expiresAt) {
            now = System.currentTimeMillis()
            delay(1000)
        }
        now = System.currentTimeMillis()
    }
    if (now >= preparation.expiresAt) {
        StatusText("绑定密钥已过期，请重新获取后再绑定")
        KitTextAction("重新获取密钥", reset, compact = true)
    } else {
        val left = (preparation.expiresAt - now).coerceAtLeast(0)
        Text(
            "绑定密钥剩余有效时间 ${left / 60000} 分 ${(left / 1000) % 60} 秒",
            style = MaterialTheme.typography.bodySmall,
            color = Kit.colors.muted,
        )
    }
}

@Composable
private fun AuthenticatorQr(uri: String) {
    val matrix = remember(uri) { runCatching { QRCodeWriter().encode(uri, BarcodeFormat.QR_CODE, 0, 0) }.getOrNull() }
    if (matrix == null) {
        StatusText("无法生成绑定二维码，请手动输入下方密钥。")
        return
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxWidth(0.62f)
                .aspectRatio(1f)
                .padding(vertical = KitSpacing.xs)
                .semantics { contentDescription = "验证器绑定二维码" },
        ) {
            drawRect(Color.White)
            val side = (size.minDimension / matrix.width).toInt()
            if (side > 0) {
                val left = ((size.width - side * matrix.width) / 2).toInt()
                val top = ((size.height - side * matrix.height) / 2).toInt()
                val cell = Size(side.toFloat(), side.toFloat())
                for (y in 0 until matrix.height) for (x in 0 until matrix.width) if (matrix.get(x, y)) {
                    drawRect(Color.Black, Offset((left + x * side).toFloat(), (top + y * side).toFloat()), cell)
                }
            }
        }
    }
}

private fun copySecret(context: Context, secret: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    if (clipboard == null) {
        FishPiNotifier.error("无法访问剪贴板")
        return
    }
    clipboard.setPrimaryClip(ClipData.newPlainText("验证器密钥", secret))
    FishPiNotifier.success("已复制验证器密钥")
}

private fun openAuthenticator(context: Context, uri: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val started = runCatching { context.startActivity(intent) }.isSuccess
    if (!started) FishPiNotifier.error("没有可用的验证器，请手动输入密钥")
}





