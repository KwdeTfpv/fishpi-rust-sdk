package dev.fishpi.mobile.ui.auth

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
import dev.fishpi.mobile.domain.session.ScanState
import dev.fishpi.mobile.ui.kit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun FullScreenScanner(back: () -> Unit, read: (String) -> Unit) {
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
    if (granted && !failure) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            CameraFrame(Modifier.fillMaxSize(), read) { failure = true }
            ScannerOverlay(back)
        }
        return
    }
    AuthBackdrop {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = Kit.sizes.page),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.md),
        ) {
            KitTopBar("扫码登录本机", back)
            Spacer(Modifier.height(KitSpacing.xl))
            if (!granted) {
                ScannerStateHeader(KitIcons.CameraAlt, "需要相机权限", "扫描另一台设备上的登录码；也可以返回改用账号密码。")
                KitButton("允许使用相机", { launcher.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth())
                KitButton(
                    "打开应用设置",
                    {
                        try {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                        } catch (_: Exception) {
                            deniedSettings = true
                        }
                    },
                    Modifier.fillMaxWidth(),
                    prominent = false,
                )
                if (deniedSettings) AuthNotice("请在系统设置 → 应用 → 本应用 → 权限中开启相机。", true)
            } else {
                ScannerStateHeader(KitIcons.WarningAmber, "无法使用相机", "无法打开后置摄像头或识别二维码。请确认相机可用后重试。")
                KitButton("重试相机", { failure = false }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ScannerOverlay(back: () -> Unit) {
    val colors = Kit.colors
    val reduced = rememberReducedMotion()
    val phase = if (reduced) {
        0.5f
    } else {
        val transition = rememberInfiniteTransition(label = "auth-scan")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
            label = "auth-scan-phase",
        )
        value
    }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "相机取景框，请把二维码放入框内" }) {
            val window = size.minDimension * 0.64f
            val left = (size.width - window) / 2f
            val top = (size.height - window) / 2f - 40.dp.toPx()
            val rect = Rect(left, top, left + window, top + window)
            val scrim = Color.Black.copy(alpha = 0.55f)
            drawRect(scrim, Offset(0f, 0f), Size(size.width, rect.top))
            drawRect(scrim, Offset(0f, rect.bottom), Size(size.width, size.height - rect.bottom))
            drawRect(scrim, Offset(0f, rect.top), Size(rect.left, rect.height))
            drawRect(scrim, Offset(rect.right, rect.top), Size(size.width - rect.right, rect.height))
            drawRoundRect(colors.accent.copy(alpha = 0.85f), rect.topLeft, rect.size, CornerRadius(20.dp.toPx()), style = Stroke(2.dp.toPx()))
            val length = 26.dp.toPx()
            val stroke = 4.dp.toPx()
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                drawLine(colors.accent, Offset(x, y), Offset(x + dx * length, y), stroke, StrokeCap.Round)
                drawLine(colors.accent, Offset(x, y), Offset(x, y + dy * length), stroke, StrokeCap.Round)
            }
            corner(rect.left, rect.top, 1f, 1f)
            corner(rect.right, rect.top, -1f, 1f)
            corner(rect.left, rect.bottom, 1f, -1f)
            corner(rect.right, rect.bottom, -1f, -1f)
            val lineY = rect.top + rect.height * phase
            drawLine(
                colors.accent.copy(alpha = 0.9f),
                Offset(rect.left + 16.dp.toPx(), lineY),
                Offset(rect.right - 16.dp.toPx(), lineY),
                2.dp.toPx(),
                StrokeCap.Round,
            )
        }
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.60f), Color.Transparent)))
                    .padding(horizontal = KitSpacing.sm),
            ) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(vertical = KitSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                ) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable(onClick = back)
                            .background(Color.Black.copy(alpha = 0.32f))
                            .semantics { contentDescription = "返回" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KitIcons.ChevronLeft, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    Text("扫码登录本机", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
                    .padding(top = 32.dp, bottom = KitSpacing.xl)
                    .navigationBarsPadding(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "将二维码放入框内，系统会自动识别",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.92f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ScannerStateHeader(icon: ImageVector, title: String, detail: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        KitIconTile(icon, Kit.colors.accent, size = 52.dp, filled = true)
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Kit.colors.text)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
    }
}

@Composable
private fun LoginQr(payload: String) {
    val matrix = remember(payload) { runCatching { QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0) }.getOrNull() }
    if (matrix == null) {
        AuthNotice("无法生成可扫描的二维码。请拒绝本次请求，再生成新码。", true)
        return
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .widthIn(max = 300.dp)
                .fillMaxWidth(0.82f)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(KitRadius.tile))
                .background(Color.White)
                .padding(KitSpacing.lg),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "仅供另一台设备扫码的短时登录二维码" }) {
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
    }
}

@Composable
private fun ScanStatusPill(state: ScanState) {
    val colors = Kit.colors
    val (label, tone) = when (state) {
        ScanState.Waiting -> "等待扫码" to colors.muted
        ScanState.Claimed -> "等待核对账号" to colors.accent
        ScanState.AppConfirmed -> "等待批准" to colors.accent
        ScanState.Approved -> "正在完成登录" to colors.success
        ScanState.Consumed -> "已完成" to colors.success
        ScanState.Denied -> "已拒绝" to colors.danger
    }
    Row(
        Modifier
            .fishPiPanel(
                shape = CircleShape,
                containerColor = tone.copy(alpha = 0.12f),
                borderColor = tone.copy(alpha = 0.40f),
                borderWidth = Kit.sizes.border,
            )
            .padding(horizontal = KitSpacing.md, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs),
    ) {
        Box(Modifier.size(6.dp).background(tone, CircleShape))
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = tone)
    }
}

@Composable
private fun ScanSteps(issuer: Boolean, state: ScanState) {
    val colors = Kit.colors
    val labels = if (issuer) listOf("生成登录码", "核对账号", "批准登录") else listOf("扫描登录码", "核对账号", "完成登录")
    val reached = when (state) {
        ScanState.Waiting -> 0
        ScanState.Claimed -> 1
        ScanState.AppConfirmed -> 2
        else -> 2
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        labels.forEachIndexed { index, label ->
            val done = index < reached
            val active = index == reached
            val tone = when {
                done -> colors.success
                active -> colors.accent
                else -> colors.muted
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    Modifier
                        .size(24.dp)
                        .background(tone.copy(alpha = if (done) 0.20f else 0.10f), CircleShape)
                        .border(Kit.sizes.border, tone.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${index + 1}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = tone)
                }
                Text(label, style = MaterialTheme.typography.labelSmall, color = tone, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

private fun scanNote(issuer: Boolean, state: ScanState): String = when (state) {
    ScanState.Waiting -> if (issuer) "用另一台设备扫描这张码，码只在短时间内有效。" else "正在检查登录码…"
    ScanState.Claimed -> if (issuer) "另一台设备已扫码，正在核对要登录的账号。" else "请确认这是你要登录的账号。"
    ScanState.AppConfirmed -> if (issuer) "另一台设备已核对账号，请确认后批准登录。" else "已核对账号，等待另一台设备批准。"
    ScanState.Approved -> if (issuer) "已批准，另一台设备正在完成登录。" else "另一台设备已同意，正在完成登录…"
    ScanState.Consumed -> "已完成。"
    ScanState.Denied -> "本次登录已被拒绝。"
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
        AuthScaffold(title = "授权其他设备登录", back = back, plain = true) {
            Spacer(Modifier.height(KitSpacing.xl))
            AuthNotice("当前没有已登录的网站会话，请先使用账号密码登录。", true)
        }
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
        if (!issuer && flow.page == ScanPage.Initial && !flow.busy) {
            FullScreenScanner(back = leave) { raw -> run { flow.scan(raw) } }
        } else {
        AuthScaffold(title = if (issuer) "授权其他设备登录" else "扫码登录本机", back = leave, brand = !issuer, plain = issuer) {
            when (flow.page) {
                ScanPage.Initial -> if (issuer) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.lg)) {
                        AuthSheet {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                                KitIconTile(KitIcons.QrCodeScanner, Kit.colors.accent, size = 44.dp, filled = true)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("为这个账号生成登录码", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("@${identity.ownerHandle}", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                                }
                                KitBadge("发码账号")
                            }
                            ScanSteps(issuer = true, state = ScanState.Waiting)
                        }
                        KitButton("为此账号生成登录码", { run { flow.create() } }, Modifier.fillMaxWidth(), enabled = !flow.busy)
                    }
                } else {
                    Spacer(Modifier.height(KitSpacing.xl))
                    AuthNotice("正在检查登录码…", false)
                }

                ScanPage.RetryClaim -> {
                    Spacer(Modifier.height(KitSpacing.md))
                    AuthSheet {
                        ScannerStateHeader(KitIcons.WarningAmber, "还没对上账号", "已读到登录码，但还没有确认要登录的账号；现在尚未登录。")
                        AuthNotice(flow.message, true)
                    }
                    if (!flow.busy) KitButton("重新检查扫码结果", { run { flow.claim() } }, Modifier.fillMaxWidth(), enabled = !flow.throttled)
                }

                ScanPage.Active -> flow.snapshot?.let { current ->
                    val state = current.state
                    val total = flow.totalSeconds.takeIf { it > 0L } ?: flow.seconds.coerceAtLeast(1L)
                    val progress = (flow.seconds.toFloat() / total).coerceIn(0f, 1f)
                    val pending = current.account
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                        if (issuer) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("发码账号", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                                    Text(identity.ownerName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                }
                                ScanStatusPill(state)
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { ScanStatusPill(state) }
                        }
                        ScanSteps(issuer, state)
                        Text(scanNote(issuer, state), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted, textAlign = TextAlign.Center)
                        if (issuer && state == ScanState.Waiting) {
                            AuthSheet {
                                current.qr?.let { LoginQr(it) }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("剩余 ${flow.seconds} 秒", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                                    Text("${(progress * 100f).toInt()}%", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                                }
                                KitProgressBar(progress)
                            }
                        }
                        if (!issuer && pending != null) {
                            AuthSheet(spacing = KitSpacing.xs) {
                                Text("将登录此设备的账号", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                                Text(pending.nickname.ifBlank { pending.name }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("@${pending.name} · ID ${pending.id}", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                            }
                        }
                        if (!issuer && state == ScanState.Approved && pending != null) {
                            LaunchedEffect(flow, state) { if (flow.canExchange) flow.exchange(identity) }
                        }
                        AuthNotice(flow.message, flow.checkRequired.not())
                        val primary: Pair<String, () -> Unit>? = when {
                            issuer && state == ScanState.AppConfirmed -> "批准登录" to { run { flow.decide(true) } }
                            !issuer && state == ScanState.Claimed && pending != null -> "确认登录" to { run { flow.decide(true, pending.id) } }
                            else -> null
                        }
                        primary?.let { (label, action) ->
                            KitButton(
                                label,
                                action,
                                Modifier.fillMaxWidth(),
                                enabled = flow.canDecide,
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            if (flow.checkRequired) {
                                KitTextAction("查询最新状态", { run { flow.refresh() } }, enabled = !flow.busy && !flow.throttled, compact = true)
                                Spacer(Modifier.width(KitSpacing.sm))
                            }
                            KitTextAction("拒绝本次登录", { run { flow.decide(false) } }, enabled = flow.canDecide && state != ScanState.Approved, compact = true, tint = Kit.colors.danger)
                        }
                    }
                }

                ScanPage.Finished -> {
                    val success = if (issuer) flow.snapshot?.state == ScanState.Consumed else flow.exchanged
                    val tint = if (success) Kit.colors.success else Kit.colors.danger
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(KitSpacing.lg)) {
                        Spacer(Modifier.height(KitSpacing.xl))
                        KitIconTile(if (success) KitIcons.CheckCircle else KitIcons.ErrorOutline, tint, size = 72.dp, filled = true)
                        Text(
                            if (success) (if (issuer) "另一台设备已登录" else "已登录此设备") else "本次扫码登录已结束",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        AuthSheet { Text(flow.message.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted) }
                        KitButton(if (issuer) "准备新码" else "重新扫描", { serial++ }, Modifier.fillMaxWidth())
                        KitTextAction("返回", back)
                    }
                }
            }
        }
        }
        if (leaving) KitDialog(
            onDismissRequest = { leaving = false },
            title = "离开本次扫码登录？",
            confirmLabel = "仅离开",
            dismissLabel = "继续查看",
            onConfirm = { leaving = false; back() },
        ) {
            Text("离开后本机不再跟进这次扫码，但不会撤回已经做出的决定；未使用的码会到期失效。想立即拒绝，请返回后选择「拒绝本次登录」。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
        }
    }
}
