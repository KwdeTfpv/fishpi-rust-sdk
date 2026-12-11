package dev.fishpi.mobile.ui.auth

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dev.fishpi.mobile.compat.auth.CameraFrame
import dev.fishpi.mobile.domain.session.OfficialScan
import dev.fishpi.mobile.domain.session.ScanPage
import dev.fishpi.mobile.domain.session.ScanSnapshot
import dev.fishpi.mobile.domain.session.ScanState
import dev.fishpi.mobile.ui.kit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun Scanner(read: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    fun permission() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(permission()) }
    var failure by remember { mutableStateOf(false) }
    var deniedSettings by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) granted = permission() }
        owner.lifecycle.addObserver(observer); onDispose { owner.lifecycle.removeObserver(observer) }
    }
    if (granted && !failure) Box(Modifier.fillMaxWidth().aspectRatio(1.2f).clip(MaterialTheme.shapes.large).background(Kit.colors.raised), contentAlignment = Alignment.Center) {
        CameraFrame(Modifier.fillMaxSize(), read) { failure = true }
        Box(Modifier.fillMaxWidth(.62f).aspectRatio(1f).border(KitSpacing.xs, Kit.colors.accent, MaterialTheme.shapes.medium))
        KitSurface(Modifier.align(Alignment.BottomCenter).padding(Kit.sizes.item), color = Kit.colors.surface, shape = MaterialTheme.shapes.small) {
            Text("将二维码放入框内", Modifier.padding(KitSpacing.sm), color = Kit.colors.text)
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        IdentityHeading("登录客户端", "扫描客户端登录码", "识别登录码后将联网核验账号；两端确认后才会登录。")
        if (!granted) {
            StatusText("尚未取得相机权限。可允许使用相机，或返回使用其他方式。")
            KitButton("允许使用相机", { launcher.launch(Manifest.permission.CAMERA) })
            KitButton("打开应用设置", { try { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) } catch (_: Exception) { deniedSettings = true } }, prominent = false)
            if (deniedSettings) StatusText("请在系统设置 → 应用 → 本应用 → 权限中开启相机。")
        } else if (failure) {
            StatusText("无法打开后置摄像头或识别二维码。请确认相机可用后重试。")
            KitButton("重试相机", { failure = false })
        }
    }
}

@Composable
private fun LoginQr(payload: String) {
    val matrix = remember(payload) { runCatching { QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0) }.getOrNull() }
    if (matrix == null) { StatusText("无法生成可扫描的二维码。请拒绝本次请求，再生成新码。"); return }
    Canvas(Modifier.fillMaxWidth(.86f).aspectRatio(1f).semantics { contentDescription = "仅供另一台设备扫码的短时登录二维码" }) {
        drawRect(Color.White)
        val side = (size.minDimension / matrix.width).toInt()
        if (side > 0) {
            val left = ((size.width - side * matrix.width) / 2).toInt()
            val top = ((size.height - side * matrix.height) / 2).toInt()
            val cell = Size(side.toFloat(), side.toFloat())
            for (y in 0 until matrix.height) for (x in 0 until matrix.width) if (matrix[x, y]) {
                drawRect(Color.Black, Offset((left + x * side).toFloat(), (top + y * side).toFloat()), cell)
            }
        }
    }
}

@Composable
internal fun LoginScanRoute(back: () -> Unit) {
    ScanRoute(issuer = false, back = back)
}

@Composable
internal fun WebAuthorizationRoute(onBack: () -> Unit) {
    ScanRoute(issuer = true, back = onBack)
}

@Composable
private fun ScanRoute(issuer: Boolean, back: () -> Unit) {
    val identity = LocalIdentity.current
    val owner = identity.session?.handle
    if (issuer && owner == null) {
        BackHandler(onBack = back)
        IdentityFrame("为另一台设备登录 App", back) { StatusText("当前没有已登录的网站会话，请先使用账号密码登录。") }
        return
    }
    var serial by remember(owner) { mutableIntStateOf(0) }
    key(issuer, owner, serial) {
        val flow = remember { OfficialScan(if (issuer) owner else null) }
        val scope = rememberCoroutineScope()
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        var leaving by remember { mutableStateOf(false) }
        DisposableEffect(flow) { onDispose { flow.close() } }
        LaunchedEffect(flow, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { while (true) { flow.updateTime(); delay(500) } }
                while (true) { flow.poll(); delay(500) }
            }
        }
        fun run(action: suspend () -> Unit) {
            if (identity.session?.handle == owner && !flow.busy) scope.launch {
                if (identity.session?.handle == owner) action()
            }
        }
        val leave: () -> Unit = {
            if (flow.page == ScanPage.Finished || (flow.page == ScanPage.Initial && !flow.busy)) back() else leaving = true
        }
        BackHandler(onBack = leave)
        IdentityFrame(if (issuer) "为另一台设备登录 App" else "扫码登录", leave, flow.busy && !flow.reading) {
            when (flow.page) {
                ScanPage.Initial -> if (issuer) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    IdentityHeading("发码账号 · @${identity.ownerHandle}", identity.ownerName, "此码用于让另一台设备登录这个账号，不会授权网页登录。需要当前会话有网站发码权限。")
                    KitButton("为此账号生成登录码", { run { flow.create() } }, enabled = !flow.busy)
                } else if (flow.busy) StatusText("正在检查登录码…", false) else Scanner { raw -> run { flow.scan(raw) } }
                ScanPage.RetryClaim -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    IdentityHeading("登录此设备", "绑定扫码请求", "绑定后才会显示要登录的账号；现在还没有登录。")
                    StatusText(flow.message)
                    if (!flow.busy) KitButton("用同一绑定证明重查", { run { flow.claim() } }, enabled = !flow.throttled)
                }
                ScanPage.Active -> flow.snapshot?.let { current -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    val account = current.account
                    if (issuer) IdentityHeading("发码账号", identity.ownerName, "@${identity.ownerHandle}")
                    else if (account != null) IdentityHeading("将登录此设备的账号", account.nickname.ifBlank { account.name }, "@${account.name} · ID ${account.id}")
                    ScanProgress(issuer, current)
                    Text("此码还剩 ${flow.seconds} 秒有效", color = Kit.colors.muted)
                    if (issuer && current.state == ScanState.Waiting) current.qr?.let { LoginQr(it) }
                    StatusText(flow.message)
                    when {
                        !issuer && current.state == ScanState.Claimed && account != null -> KitButton("确认登录 @${account.name}", { run { flow.decide(true, account.id) } }, enabled = flow.canDecide)
                        issuer && current.state == ScanState.AppConfirmed -> KitButton("批准这台设备登录 @${identity.ownerHandle}", { run { flow.decide(true) } }, enabled = flow.canDecide)
                        !issuer && current.state == ScanState.Approved -> KitButton("换码并登录此设备", { run { flow.exchange(identity) } }, enabled = flow.canExchange)
                    }
                    if (flow.checkRequired) KitButton("查询最新状态", { run { flow.refresh() } }, enabled = !flow.busy && !flow.throttled, prominent = false)
                    KitButton("拒绝本次登录", { run { flow.decide(false) } }, enabled = flow.canDecide, prominent = false)
                } }
                ScanPage.Finished -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    IdentityHeading(if (issuer) "发码端" else "扫码端", "本次请求已结束")
                    StatusText(flow.message, false)
                    KitButton(if (issuer) "准备新码" else "重新扫描", { serial++ })
                    KitTextAction("返回", back)
                }
            }
        }
        if (leaving) KitDialog(onDismissRequest = { leaving = false }, title = "离开本次扫码登录？", confirmLabel = "仅离开", dismissLabel = "继续查看", onConfirm = { leaving = false; back() }) {
            Text("仅离开会停止本机跟进，不会撤回已经提交的决定。未消费的码会到期；如果要立即拒绝，请返回后选择“拒绝本次登录”。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
        }
    }
}

@Composable
private fun ScanProgress(issuer: Boolean, current: ScanSnapshot) {
    Text(when (current.state) {
        ScanState.Waiting -> "请用要登录的设备扫码。不要分享或转发此码。"
        ScanState.Claimed -> if (issuer) "另一台设备已扫码，正在等待对方核对账号。" else "请核对账号。不是你要登录的账号，请拒绝。"
        ScanState.AppConfirmed -> if (issuer) "扫码端已确认此账号。请核对另一台设备是你本人正在操作的设备，再批准登录。" else "本机已确认账号，请回到生成二维码的一端批准登录。"
        ScanState.Approved -> if (issuer) "已批准，正在等待对方换码；尚不能确定登录完成。" else "双端均已确认。换码将为此设备保存独立的 App 凭据，不会复制发码端会话。"
        ScanState.Consumed -> "请求已消费。"
        ScanState.Denied -> "请求已被拒绝。"
    })
}

