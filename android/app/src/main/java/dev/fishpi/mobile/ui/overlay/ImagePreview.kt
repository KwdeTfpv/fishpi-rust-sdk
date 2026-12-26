package dev.fishpi.mobile.ui.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.asDrawable
import coil3.compose.AsyncImagePainter

internal fun Drawable.previewFrame(): Bitmap? {
    if (this is BitmapDrawable) return bitmap.takeUnless { it.isRecycled }
    if (intrinsicWidth <= 0 || intrinsicHeight <= 0) return null
    val ratio = minOf(1f, 512f / maxOf(intrinsicWidth, intrinsicHeight))
    val width = (intrinsicWidth * ratio).toInt().coerceAtLeast(1)
    val height = (intrinsicHeight * ratio).toInt().coerceAtLeast(1)
    val previous = copyBounds()
    return try {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            setBounds(0, 0, width, height)
            draw(Canvas(it))
        }
    } catch (_: RuntimeException) {
        null
    } finally {
        bounds = previous
    }
}

internal class ImagePreview(private val resources: android.content.res.Resources) {
    private var image: coil3.Image? = null

    fun loaded(state: AsyncImagePainter.State.Success) {
        image = state.result.image
    }

    fun frame(): Bitmap? = image?.asDrawable(resources)?.previewFrame()
}

@Composable
internal fun rememberImagePreview(source: String): ImagePreview {
    val resources = LocalContext.current.resources
    return remember(source, resources) { ImagePreview(resources) }
}
