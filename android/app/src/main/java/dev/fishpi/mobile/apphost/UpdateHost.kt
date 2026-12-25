package dev.fishpi.mobile.apphost

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.fishpi.mobile.FishPiApplication
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.data.UpdateChecker

@Composable
internal fun UpdateHost(content: @Composable (check: () -> Unit) -> Unit) {
    val context = LocalContext.current
    val updates = (context.applicationContext as FishPiApplication).updates
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        updates.permissionResult(context.packageManager.canRequestPackageInstalls())
    }
    LaunchedEffect(updates) { updates.attach() }
    val confirmation = updates.confirmation
    LaunchedEffect(confirmation, lifecycle) {
        if (confirmation != null) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (updates.confirmation === confirmation) {
                updates.confirmed()
                try { context.startActivity(confirmation) }
                catch (_: Exception) { updates.installError("无法打开系统安装确认，请重试") }
            }
        }
    }
    content { updates.checkNow() }
    if (updates.history) UpdateHistoryDialog({ updates.showHistory(false) }, updates::choose)
    val state = updates.state ?: return
    if (updates.visible) UpdateDialog(state) { action ->
        when (action) {
            UpdateAction.Hide -> updates.hide()
            UpdateAction.Web -> try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.releasePage(state.info))))
            } catch (_: Exception) { FishPiNotifier.error("无法打开官方发布页，请检查浏览器设置") }
            UpdateAction.Install -> if (context.packageManager.canRequestPackageInstalls()) {
                updates.install()
            } else {
                updates.permissionRequested()
                try {
                    permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                } catch (_: Exception) { updates.installError("无法打开授权页面，请在系统设置中允许安装未知应用") }
            }
            else -> updates.control(action)
        }
    }
}
