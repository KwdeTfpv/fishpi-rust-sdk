package dev.fishpi.mobile.ui.auth

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.fishpi.mobile.compat.auth.ChallengeBrowser
import dev.fishpi.mobile.domain.session.CaptchaVerification
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitBrandLoading
import dev.fishpi.mobile.ui.kit.KitButton
import dev.fishpi.mobile.ui.kit.KitIconButton
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitSurface
import dev.fishpi.mobile.ui.kit.rememberReducedMotion
import kotlinx.coroutines.delay

private val captchaIdPattern = Regex("^[A-Za-z0-9_-]{1,128}$")

private sealed class GateState {
    data object Loading : GateState()
    data object Active : GateState()
    data class Failed(val message: String) : GateState()
}

@Composable
internal fun CaptchaGateHost() {
    val request by CaptchaVerification.request.collectAsState(initial = null)
    val pending = request ?: return
    key(pending.id) {
        CaptchaGateDialog(
            captchaId = pending.captchaId,
            onCancel = { CaptchaVerification.resolve(pending.id, null) },
            onProof = { CaptchaVerification.resolve(pending.id, it) },
        )
    }
}

@Composable
private fun CaptchaGateDialog(captchaId: String, onCancel: () -> Unit, onProof: (String) -> Unit) {
    var state by remember { mutableStateOf<GateState>(GateState.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    val reduced = rememberReducedMotion()
    val valid = remember(captchaId) { captchaIdPattern.matches(captchaId) }
    LaunchedEffect(valid) {
        if (!valid) state = GateState.Failed("验证配置无效，请稍后重试。")
    }
    LaunchedEffect(attempt) {
        if (!valid) return@LaunchedEffect
        delay(15_000)
        if (state is GateState.Loading) state = GateState.Failed("验证组件加载超时，请检查网络后重试。")
    }
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            val sheetHeight = (maxHeight * 0.78f).coerceAtMost(480.dp)
            KitSurface(
                Modifier.fillMaxWidth().widthIn(max = 560.dp).height(sheetHeight),
                shape = RoundedCornerShape(Kit.sizes.card),
                color = Kit.colors.surface,
                border = BorderStroke(1.dp, Kit.colors.outline.copy(alpha = 0.6f)),
                shadowElevation = 24.dp,
            ) {
                Column(
                    Modifier.fillMaxHeight().padding(Kit.sizes.section),
                    verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
                ) {
                    Header(onCancel)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(Kit.sizes.field))
                            .background(Kit.colors.soft),
                    ) {
                        if (valid && state !is GateState.Failed) {
                            val instance = attempt
                            key(instance) {
                                ChallengeBrowser(
                                    Modifier.fillMaxSize(),
                                    captchaId,
                                    result = { if (attempt == instance && state !is GateState.Failed) onProof(it) },
                                    fail = { if (attempt == instance) state = GateState.Failed(it) },
                                    loading = { if (attempt == instance && it && state !is GateState.Failed) state = GateState.Loading },
                                    ready = { if (attempt == instance && state is GateState.Loading) state = GateState.Active },
                                    closed = { if (attempt == instance) state = GateState.Failed("验证已取消，请重新验证。") },
                                    product = "bind",
                                )
                            }
                        }
                        Crossfade(
                            targetState = state,
                            animationSpec = if (reduced) snap() else tween(180),
                            label = "captcha-state",
                        ) { current ->
                            when (current) {
                                GateState.Loading -> Box(
                                    Modifier.fillMaxSize().background(Kit.colors.soft.copy(alpha = 0.96f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    KitBrandLoading("正在加载验证…", "首次加载可能需要几秒")
                                }
                                GateState.Active -> Unit
                                is GateState.Failed -> Failure(
                                    message = current.message,
                                    onRetry = { attempt += 1; state = GateState.Loading },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "安全验证",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = Kit.colors.text,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                "完成验证后继续当前操作",
                style = MaterialTheme.typography.bodySmall,
                color = Kit.colors.muted,
            )
        }
        KitIconButton(KitIcons.Close, "关闭验证", onClose, tint = Kit.colors.muted)
    }
}

@Composable
private fun Failure(message: String, onRetry: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Kit.colors.soft.copy(alpha = 0.97f))
            .padding(Kit.sizes.section)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(KitIcons.WarningAmber, null, tint = Kit.colors.danger, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(12.dp))
        Text(
            "验证未完成",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = Kit.colors.text,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = Kit.colors.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(16.dp))
        KitButton("重新加载", onRetry)
    }
}


