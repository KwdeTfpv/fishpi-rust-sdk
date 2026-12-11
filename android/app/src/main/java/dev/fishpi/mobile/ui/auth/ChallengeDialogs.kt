package dev.fishpi.mobile.ui.auth

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.fishpi.mobile.compat.auth.ChallengeBrowser
import dev.fishpi.mobile.domain.session.Registration
import dev.fishpi.mobile.domain.session.RegistrationIssue
import dev.fishpi.mobile.ui.kit.*
import kotlinx.coroutines.CancellationException

@Composable
private fun DialogFrame(title: String, busy: Boolean, onDismiss: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        KitSurface(Modifier.fillMaxWidth().fillMaxHeight(.88f).padding(Kit.sizes.page), shape = MaterialTheme.shapes.large, color = Kit.colors.surface, contentColor = Kit.colors.text) {
            Column(Modifier.fillMaxSize()) {
                KitTopBar(title, onDismiss)
                body()
                KitTextAction("取消验证", onDismiss, modifier = Modifier.padding(Kit.sizes.item))
            }
        }
    }
}

@Composable
internal fun CaptchaResultDialog(onDismiss: () -> Unit, onResult: (String, (String) -> Unit) -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }; var id by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(true) }; var submitting by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        try { id = Registration.captchaOptions() } catch (cancelled: CancellationException) { throw cancelled }
        catch (issue: RegistrationIssue) { busy = false; message = issue.notice }
        catch (_: Exception) { busy = false; message = "无法初始化人机验证，请重新加载。" }
    }
    DialogFrame("极验 · 人机验证", busy || submitting, onDismiss) {
        val current = id
        when {
            message != null -> Column(Modifier.weight(1f).padding(Kit.sizes.section), verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
                StatusText(message); KitButton("重新加载极验", { busy = true; submitting = false; message = null; id = null; attempt++ })
            }
            submitting || current == null -> Box(Modifier.weight(1f).padding(Kit.sizes.section)) { Text(if (submitting) "正在向服务器校验结果…" else "正在获取验证配置…") }
            else -> key(attempt) { ChallengeBrowser(Modifier.fillMaxWidth().weight(1f), current, { value ->
                submitting = true; onResult(value) { submitting = false; message = it }
            }, { message = it }, { busy = it }) }
        }
    }
}
