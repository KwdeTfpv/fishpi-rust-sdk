package dev.fishpi.mobile.ui.overlay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

internal data class ImageViewerRequest(
    val images: List<String>,
    val startIndex: Int,
    val preview: android.graphics.Bitmap? = null,
)

internal typealias OpenMessageImage = (ImageViewerRequest) -> Unit

internal sealed interface MediaOverlayRequest {
    data class Image(val request: ImageViewerRequest) : MediaOverlayRequest
    data class Video(val url: String, val session: PlaybackSession?) : MediaOverlayRequest
}

internal class MediaOverlayController {
    var request by mutableStateOf<MediaOverlayRequest?>(null)
        private set

    fun open(image: ImageViewerRequest) {
        if (image.images.getOrNull(image.startIndex).isNullOrBlank()) return
        request = MediaOverlayRequest.Image(image)
    }

    fun open(images: List<String>, index: Int, preview: android.graphics.Bitmap? = null) =
        open(ImageViewerRequest(images, index, preview))

    fun open(url: String) = open(listOf(url), 0)

    fun openVideo(session: PlaybackSession, url: String) {
        if (url.isNotBlank()) request = MediaOverlayRequest.Video(url, session)
    }

    fun openVideo(url: String) {
        if (url.isNotBlank()) request = MediaOverlayRequest.Video(url, null)
    }

    fun dismiss() {
        request = null
    }
}

internal val LocalMediaOverlay = staticCompositionLocalOf<MediaOverlayController> {
    error("未提供媒体预览控制器")
}
