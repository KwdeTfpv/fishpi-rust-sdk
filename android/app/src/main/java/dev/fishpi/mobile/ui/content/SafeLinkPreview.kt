package dev.fishpi.mobile.ui.content

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import dev.fishpi.mobile.compat.content.LocalContentNavigation
import dev.fishpi.mobile.compat.content.safeWebSource
import dev.fishpi.mobile.platform.isDownloadableFile
import dev.fishpi.mobile.shared.content.ContentLinkTarget
import dev.fishpi.mobile.shared.content.contentLinkTarget
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.utils.isFishPiHost
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
internal fun SafeLinkPreview(url: String, onDismiss: () -> Unit) {
    val source = remember(url) { safeWebSource(url) }
    val target = remember(source) { source?.let(::contentLinkTarget) }
    val inApp = remember(target) {
        target is ContentLinkTarget.Web && source?.toHttpUrlOrNull()?.host?.isFishPiHost() == true
    }
    val navigation by rememberUpdatedState(LocalContentNavigation.current)
    val close by rememberUpdatedState(onDismiss)
    val handler = LocalUriHandler.current
    var problem by remember(url) { mutableStateOf<String?>(null) }
    val file = remember(source) { source?.takeIf(::isDownloadableFile) }
    if (file != null) {
        FileDownloadDialog(url = file, onDismiss = close)
        return
    }
    LaunchedEffect(url) {
        if (source == null || inApp) return@LaunchedEffect
        if (navigation?.open(target) == true) close()
    }
    if (inApp && source != null) {
        InAppLinkBrowser(source, onDismiss)
        return
    }
    KitDialog(
        onDismissRequest = onDismiss,
        title = if (source == null) "不支持的链接" else "打开外部链接？",
        actions = {
            KitTextAction("关闭", onDismiss, compact = true)
            if (source != null) KitTextAction("在浏览器打开", { runCatching { handler.openUri(source) }.onSuccess { close() }.onFailure { problem = "没有可用的浏览器" } }, compact = true)
        },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (source != null) { Text(Uri.parse(source).host.orEmpty(), style = MaterialTheme.typography.titleMedium); Text(source) }
            else Text("仅支持 HTTP 和 HTTPS 网址。")
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
