package dev.fishpi.mobile.ui.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.compat.content.LocalContentNavigation
import dev.fishpi.mobile.compat.content.safeWebSource
import dev.fishpi.mobile.platform.isDownloadableFile
import dev.fishpi.mobile.shared.content.ContentLinkTarget
import dev.fishpi.mobile.shared.content.contentLinkTarget

@Composable
internal fun ContentLinkPage(
    url: String,
    onDismiss: () -> Unit,
    onLocate: ((String) -> Unit)? = null,
) {
    val source = remember(url) { safeWebSource(url) }
    val target = remember(source) { source?.let(::contentLinkTarget) }
    val download = remember(source) { source?.takeIf(::isDownloadableFile) }
    val navigation by rememberUpdatedState(LocalContentNavigation.current)
    val dismiss by rememberUpdatedState(onDismiss)
    val locate by rememberUpdatedState(onLocate)
    var browserUrl by remember(url) { mutableStateOf<String?>(null) }
    var pendingDownload by remember(url) { mutableStateOf<String?>(null) }
    LaunchedEffect(url) {
        when {
            source == null -> {
                dismiss()
                FishPiNotifier.error("仅支持有效的 HTTP 或 HTTPS 链接")
            }
            download != null -> pendingDownload = download
            target is ContentLinkTarget.RoomMessage && locate != null -> {
                dismiss()
                locate?.invoke(target.id)
            }
            navigation?.open(target) == true -> dismiss()
            else -> browserUrl = source
        }
    }
    browserUrl?.let { InAppLinkBrowser(it, onDismiss) }
    pendingDownload?.let { file ->
        FileDownloadDialog(
            url = file,
            onDismiss = {
                pendingDownload = null
                dismiss()
            },
        )
    }
}
