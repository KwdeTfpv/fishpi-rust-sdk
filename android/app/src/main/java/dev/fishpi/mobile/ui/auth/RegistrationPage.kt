package dev.fishpi.mobile.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.domain.session.Registration
import dev.fishpi.mobile.domain.session.RegistrationDetails
import dev.fishpi.mobile.domain.session.RegistrationIssue
import dev.fishpi.mobile.domain.session.RegistrationMode
import dev.fishpi.mobile.domain.session.RegistrationPolicy
import dev.fishpi.mobile.ui.kit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

private const val DefaultReferral = "Kirito"

@Composable
internal fun RegisterRoute(onBack: () -> Unit, onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var policy by remember { mutableStateOf<RegistrationPolicy?>(null) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var invite by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<RegistrationDetails?>(null) }
    var smsAccepted by remember { mutableStateOf(false) }
    var captcha by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmExit by remember { mutableStateOf(false) }
    var confirmEdit by remember { mutableStateOf(false) }
    var checkLogin by remember { mutableStateOf(false) }
    val busy = reading || writing
    val ref = DefaultReferral
    val validRef = ref.isEmpty() || Registration.namePattern.matches(ref)
    val options = policy
    val current = pending

    suspend fun readOptions() {
        if (reading || writing || !validRef) return
        reading = true; policy = null; error = null
        try { policy = Registration.options(ref) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: RegistrationIssue) { error = failure.notice }
        finally { reading = false }
    }
    fun refresh() { scope.launch { readOptions() } }
    fun back() {
        if (writing) return
        if (current != null || name.isNotBlank() || phone.isNotBlank() || invite.isNotBlank()) confirmExit = true
        else onBack()
    }
    BackHandler(onBack = ::back)
    LaunchedEffect(Unit) { readOptions() }

    IdentityFrame("注册账号", ::back, busy) {
        val title = when {
            current != null -> "完成注册"
            options == null -> "读取注册条件"
            !options.enabled -> "暂不开放注册"
            options.mode == RegistrationMode.Invitation -> "邀请注册"
            else -> "开放注册"
        }
        IdentityHeading("摸鱼派社区 · 账号注册", title, "确认邀请条件、填写资料，再通过短信验证完成激活。")
        if (error != null) StatusText(error)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            StepHeader(1, "邀请与条件")
            InviterRow(DefaultReferral)
            when {
                options == null -> Text(
                    if (reading) "正在读取站点注册条件…" else "尚未读取注册条件。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Kit.colors.muted,
                )
                !options.enabled -> StatusText("站点现在不接受注册，已有邀请码或邀请链接也不能注册。", false)
                current == null -> {
                    Text(
                        if (options.mode == RegistrationMode.Invitation) "当前为邀请注册，需要一枚有效邀请码。" else "当前开放注册，邀请码可选。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kit.colors.muted,
                    )
                    if (options.referral == ref) StatusText(when {
                        options.referralAccepted && options.mode == RegistrationMode.Invitation -> "此邀请人具有邀请链接资格，可免填邀请码。"
                        options.referralAccepted -> "此邀请人具有邀请链接资格。"
                        else -> "此邀请人未取得邀请链接资格。仍可继续，但需要已激活的用户作邀请人。"
                    }, false)
                }
            }
            if (current == null) {
                KitButton(
                    if (reading) "正在查询…" else if (options == null) "查询注册条件" else "重新查询条件",
                    ::refresh,
                    Modifier.fillMaxWidth(),
                    enabled = !busy && validRef,
                    prominent = options == null,
                )
            }
        }
        if (current == null && options != null && options.enabled) {
            val checked = options.referral == ref
            val username = name.trim()
            val validName = username.length in options.nameLength && Registration.namePattern.matches(username)
            val validPhone = Registration.phonePattern.matches(phone)
            val invitationMode = options.mode == RegistrationMode.Invitation
            val usableInvite = if (invitationMode) invite.trim() else ""
            val validInvite = (usableInvite.isEmpty() && !options.needsInvite) || Registration.invitePattern.matches(usableInvite)
            val detailsReady = !busy && checked && validName && validPhone && validRef
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                StepHeader(2, "填写资料")
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Field("用户名", name, { name = it; error = null }, !busy)
                        Text("${options.nameLength.first}–${options.nameLength.last} 位英文字母、数字或连字符。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                        if (name.isNotEmpty() && !validName) StatusText("用户名不符合站点长度或字符要求。")
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Field("手机号", phone, { phone = it.trim(); error = null }, !busy, KeyboardType.Phone)
                        if (phone.isNotEmpty() && !validPhone) StatusText("请输入 1 开头的 11 位手机号。")
                    }
                    if (invitationMode) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Field(if (options.needsInvite) "邀请码（必填）" else "邀请码（可选）", invite, { invite = it; error = null }, !busy)
                            if (usableInvite.isNotEmpty() && !validInvite) StatusText("邀请码须为 16 位英文字母或数字。")
                            Text("邀请码会为该手机号预留一天，重新申请可延长预留。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                        }
                    }
                }
                Text("申请短信前先完成人机验证；验证码有效期一天。若已申请过同一份资料，请先查看已收到的短信。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                KitButton("验证并申请短信", { if (!writing) { error = null; captcha = true } }, Modifier.fillMaxWidth(), detailsReady && validInvite)
                KitButton("已有注册短信，使用手机号继续", {
                    pending = RegistrationDetails("", phone, ref); smsAccepted = false; checkLogin = false; error = null
                }, Modifier.fillMaxWidth(), !busy && checked && validPhone && validRef, prominent = false)
            }
        }
        if (current != null) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                StepHeader(3, "短信与激活")
                val maskedPhone = "${current.phone.take(3)}••••${current.phone.takeLast(4)}"
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (current.name.isEmpty()) maskedPhone else "${current.name} · $maskedPhone",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    if (current.referral.isNotEmpty()) InfoRow("邀请人", current.referral)
                }
                StatusText(if (smsAccepted) "短信申请已受理，不代表短信已经送达。" else "请使用以上资料申请的验证码；完成时必须沿用申请短信时的邀请人。", false)
                KitButton("修改资料或重新申请短信", { confirmEdit = true }, enabled = !busy && !checkLogin, prominent = false)
            }
            if (checkLogin) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    StatusText("无法确认账号是否激活。请先尝试登录；本页不会再次提交注册。", false)
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { KitTextAction("返回登录核对", onBack, compact = true) }
                }
            } else if (options != null && options.enabled) {
                key(current) {
                    RegistrationCompletion(options, !busy, writing, { error = null }) { code, password, role, mbti ->
                        if (!writing) {
                            writing = true; error = null
                            scope.launch {
                                try {
                                    Registration.complete(current, code, password, role, mbti)
                                    onDone(current.name)
                                } catch (cancelled: CancellationException) { throw cancelled }
                                catch (failure: RegistrationIssue) {
                                    error = failure.notice; checkLogin = failure.outcomeUnknown
                                    if (failure.siteClosed) policy = null
                                } finally { writing = false }
                            }
                        }
                    }
                }
            }
        }
        KitButton("返回登录", ::back, enabled = !writing, prominent = false)
    }
    if (captcha && current == null && options != null) {
        CaptchaResultDialog(onDismiss = { captcha = false }) { proof, _ ->
            captcha = false
            if (!writing) {
                writing = true; error = null
                val details = RegistrationDetails(name.trim(), phone, ref)
                val invitation = if (options.mode == RegistrationMode.Invitation) invite.trim() else ""
                scope.launch {
                    try {
                        Registration.requestSms(details, invitation, proof)
                        pending = details; smsAccepted = true; checkLogin = false
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: RegistrationIssue) {
                        error = failure.notice
                        if (failure.outcomeUnknown) { pending = details; smsAccepted = false; checkLogin = false }
                        if (failure.siteClosed) policy = null
                    } finally { writing = false }
                }
            }
        }
    }
    if (confirmEdit) KitDialog(onDismissRequest = { confirmEdit = false }, title = "返回短信申请资料？", confirmLabel = "修改资料", dismissLabel = "保留本次资料", onConfirm = { confirmEdit = false; pending = null; error = null; checkLogin = false; refresh() }) {
        Text("不会自动发送短信。用户名、手机号或邀请资料改变后，需要重新验证并申请新的验证码。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
    }
    if (confirmExit) KitDialog(onDismissRequest = { confirmExit = false }, title = "离开注册？", confirmLabel = "返回登录", dismissLabel = "继续注册", onConfirm = onBack) {
        Text("本页资料不会保存。已有短信可在有效期内使用原资料继续；若已经提交注册，请先尝试登录。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
    }
}

@Composable
private fun StepHeader(index: Int, title: String) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(Kit.colors.accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Text("$index", style = MaterialTheme.typography.labelMedium, color = Kit.colors.accent, fontWeight = FontWeight.Bold)
        }
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun InviterRow(name: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Kit.colors.soft.copy(alpha = 0.55f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("邀请人", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        }
        Text("已固定", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        Spacer(Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RegistrationCompletion(
    policy: RegistrationPolicy, enabled: Boolean, writing: Boolean,
    clearError: () -> Unit, submit: (String, String, Int?, String) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var role by remember(policy) { mutableStateOf<Int?>(null) }
    var mbti by remember { mutableStateOf("") }
    val mbtiValue = mbti.trim().uppercase(Locale.ROOT)
    val mbtiValid = mbtiValue.isEmpty() || Registration.mbtiPattern.matches(mbtiValue)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        StepHeader(4, "设置登录信息")
        Field("六位短信验证码", code, { code = it.trim(); clearError() }, enabled, KeyboardType.NumberPassword)
        if (code.isNotEmpty() && !Registration.smsPattern.matches(code)) StatusText("验证码须为 6 位数字。")
        Field("新密码", password, { password = it; clearError() }, enabled, KeyboardType.Password)
        Field("确认新密码", confirm, { confirm = it; clearError() }, enabled, KeyboardType.Password)
        if (confirm.isNotEmpty() && password != confirm) StatusText("两次输入的密码不一致。")
        if (policy.roles.isNotEmpty()) {
            Text("社区角色（可选）")
            KitChip("站点默认", role == null, { role = null }, enabled = enabled)
            for (option in policy.roles) KitChip(option.label, role == option.value, { role = option.value }, enabled = enabled)
        }
        Field("MBTI（可选，如 INFJ-T）", mbti, { mbti = it }, enabled)
        if (!mbtiValid) StatusText("请输入有效的四字母类型，可带 -A 或 -T。")
        KitButton(if (writing) "正在提交注册…" else "确认创建账号", { submit(code, password, role, mbtiValue) }, Modifier.fillMaxWidth(),
            enabled && Registration.smsPattern.matches(code) && password.isNotEmpty() && password == confirm && mbtiValid)
        Text("成功后请使用账号密码登录。若提交后没有收到回执，请先尝试登录，不要重复创建账号。", color = Kit.colors.muted)
    }
}

