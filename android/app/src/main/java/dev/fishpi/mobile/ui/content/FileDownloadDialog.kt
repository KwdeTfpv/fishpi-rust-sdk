package dev.fishpi.mobile.ui.content

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.platform.downloadFileName
import dev.fishpi.mobile.platform.enqueueFileDownload
import dev.fishpi.mobile.platform.isInstallablePackage
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitRadius
import dev.fishpi.mobile.ui.kit.KitSpacing

@Composable
internal fun FileDownloadDialog(url: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val name = remember(url) { downloadFileName(url) }
    val host = remember(url) { runCatching { Uri.parse(url).host }.getOrNull().orEmpty() }
    val extension = remember(name) { name.substringAfterLast('.', "").uppercase().take(4).ifBlank { "FILE" } }
    val installable = remember(url) { isInstallablePackage(url) }
    var failed by remember(url) { mutableStateOf(false) }
    var started by androidx.compose.runtime.saveable.rememberSaveable(url) { mutableStateOf(false) }
    var denied by remember(url) { mutableStateOf(false) }
    fun submit() {
        if (enqueueFileDownload(context, url)) {
            FishPiNotifier.show("已加入系统下载队列")
            onDismiss()
        } else {
            failed = true
            started = false
        }
    }
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (started) {
            if (granted) submit() else { started = false; denied = true }
        }
    }
    var notificationsBlocked by remember(url) { mutableStateOf(!canNotifyDownloads(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsBlocked = !canNotifyDownloads(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    KitDialog(
        onDismissRequest = onDismiss,
        title = if (installable) "下载安装包？" else "下载文件？",
        dismissLabel = "取消",
        confirmLabel = when {
            failed -> "重试"
            installable -> "下载安装包"
            else -> "下载"
        },
        confirmEnabled = !started,
        onConfirm = {
            if (!started) {
                failed = false
                started = true
                denied = false
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                    context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                ) {
                    runCatching { permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }
                        .onFailure { started = false; denied = true }
                } else submit()
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(KitRadius.control))
                    .background(Kit.colors.accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    extension,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Kit.colors.accent,
                )
            }
            Column(Modifier.weight(1f).padding(start = KitSpacing.sm)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Kit.colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (host.isNotBlank()) {
                    Text(
                        host,
                        style = MaterialTheme.typography.bodySmall,
                        color = Kit.colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Text(
            when {
                installable && !notificationsBlocked -> "保存到系统「下载」目录，完成后点击通知安装。"
                installable -> "保存到系统「下载」目录，完成后可在「下载」应用中找到安装包。"
                notificationsBlocked -> "保存到系统「下载」目录。"
                else -> "保存到系统「下载」目录，可在通知栏查看进度。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = Kit.colors.muted,
            modifier = Modifier.padding(top = KitSpacing.sm),
        )
        if (notificationsBlocked) {
            Spacer(Modifier.height(KitSpacing.xs))
            NotificationHint { openNotificationSettings(context) }
        }
        Text("文件名将附加随机编号，避免覆盖同名文件。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        if (denied) {
            Text("需要存储权限才能下载，点此打开应用设置后重试。", color = Kit.colors.danger,
                modifier = Modifier.clickable {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { FishPiNotifier.error("请在系统设置中授予存储权限") }
                })
        }
        if (failed) {
            Spacer(Modifier.height(KitSpacing.sm))
            DownloadFailureHint()
        }
    }
}

@Composable
private fun NotificationHint(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(KitRadius.control))
            .clickable(role = Role.Button, onClickLabel = "打开通知设置", onClick = onOpenSettings)
            .padding(horizontal = KitSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            KitIcons.NotificationsNone,
            contentDescription = null,
            tint = Kit.colors.muted,
            modifier = Modifier.size(18.dp),
        )
        Text(
            "通知已关闭，下载进度不会显示在通知栏",
            modifier = Modifier.weight(1f).padding(horizontal = KitSpacing.xs),
            style = MaterialTheme.typography.bodySmall,
            color = Kit.colors.muted,
        )
        Text(
            "去开启",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Kit.colors.accent,
        )
    }
}

@Composable
private fun DownloadFailureHint() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            KitIcons.WarningAmber,
            contentDescription = null,
            tint = Kit.colors.danger,
            modifier = Modifier.size(18.dp),
        )
        Text(
            "无法开始下载，请检查网络或链接后重试",
            modifier = Modifier.padding(start = KitSpacing.xs),
            style = MaterialTheme.typography.bodySmall,
            color = Kit.colors.danger,
        )
    }
}

private fun canNotifyDownloads(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(intent) }.isFailure) {
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        if (context !is Activity) fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(fallback) }
    }
}
