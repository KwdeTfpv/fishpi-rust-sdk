package dev.fishpi.mobile.compat.feed

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.media.rememberChatAttachmentPicker
import dev.fishpi.mobile.ui.overlay.LocalMediaOverlay

internal data class FeedMediaPicker(val gallery: () -> Unit, val camera: () -> Unit)

@Composable
internal fun rememberFeedMediaPicker(onPicked: (Uri, Boolean) -> Unit, onError: (String) -> Unit, restoring: Boolean = false): FeedMediaPicker {
    val currentPicked by rememberUpdatedState(onPicked)
    val currentError by rememberUpdatedState(onError)
    val picker = rememberChatAttachmentPicker(
        draftKey = "publication",
        restoring = restoring,
        onPicked = { uri, video -> currentPicked(uri, video) },
        onError = { currentError(it) },
    )
    return remember(picker) {
        FeedMediaPicker(
            gallery = { runCatching(picker::openGallery).onFailure { currentError("无法打开相册") } },
            camera = { runCatching(picker::openCamera).onFailure { currentError("无法打开相机，可从相册选取") } },
        )
    }
}

@Composable
internal fun rememberFeedMediaPreview(): (String, Boolean) -> Unit {
    val viewer = LocalMediaOverlay.current
    val sources = dev.fishpi.mobile.compat.content.LocalContentSources.current
    return remember(viewer, sources) {
        { uri, video -> val picked = sources.allowPicked(Uri.parse(uri)); if (video) viewer.openVideo(picked) else viewer.open(picked) }
    }
}

@Composable
internal fun FeedImage(model: Any?, description: String, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    AsyncImage(
        model = model,
        contentDescription = description,
        imageLoader = rememberFishPiImageLoader(),
        contentScale = scale,
        modifier = modifier,
    )
}

@Composable
internal fun FeedRichContent(html: String, onOpenUser: (String) -> Unit) {
    dev.fishpi.mobile.ui.content.RichContent(html, onOpenUser)
}
