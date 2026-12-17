package dev.fishpi.mobile.ui.content

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.clickable
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.ui.components.FishPiFullScreenDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val CropOutputWidth = 1200
private const val CropDecodeCap = 2048
private const val CropMaxZoom = 3f

internal enum class WallpaperTarget(val fileNamePrefix: String, val editorTitle: String) {
    Room("room-wallpaper", "调整聊天壁纸"),
    App("app-wallpaper", "调整全局背景"),
}

@Composable
internal fun WallpaperCropper(uri: Uri, target: WallpaperTarget, onCancel: () -> Unit, onApply: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var failure by remember(uri) { mutableStateOf("") }
    var saving by remember(uri) { mutableStateOf(false) }
    var frameSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember(uri) { mutableStateOf(0f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    val backdrop = remember(source) { source?.let { blurredThumb(it) }?.asImageBitmap() }

    androidx.compose.runtime.LaunchedEffect(uri) {
        val loaded = withContext(Dispatchers.IO) { runCatching { decodeBitmap(context, uri) }.getOrNull() }
        if (loaded == null) failure = "无法读取这张图片" else source = loaded
    }

    val bitmap = source
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val frame = frameSize.toSize()
    val fitted = if (bitmap != null && frame.width > 0f) fitScale(bitmap, frame) else 0f
    val filled = if (bitmap != null && frame.width > 0f) coverScale(bitmap, frame) else 0f
    androidx.compose.runtime.LaunchedEffect(filled) {
        if (filled > 0f && scale <= 0f) scale = filled
    }

    FishPiFullScreenDialog(onDismissRequest = onCancel) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("取消", Modifier.clickable(onClick = onCancel).padding(vertical = 4.dp), color = Color.White, style = MaterialTheme.typography.titleSmall)
                Text(target.editorTitle, color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (saving) "处理中…" else "应用",
                    Modifier.clickable(enabled = bitmap != null && !saving) {
                        if (bitmap == null || scale <= 0f || frame.width <= 0f || saving) return@clickable
                        saving = true
                        scope.launch {
                            val path = withContext(Dispatchers.IO) { runCatching { bake(context, bitmap, frame, scale, offset, target) }.getOrNull() }
                            saving = false
                            if (path == null) failure = "无法生成壁纸" else onApply(path)
                        }
                    }.padding(vertical = 4.dp),
                    color = if (bitmap != null && !saving) Color.White else Color.White.copy(alpha = 0.45f),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .onSizeChanged { frameSize = it }
                    .pointerInput(bitmap, frameSize) {
                        if (bitmap == null || frameSize.width <= 0) return@pointerInput
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val size = frameSize.toSize()
                            val next = (scale * zoom).coerceIn(fitScale(bitmap, size), coverScale(bitmap, size) * CropMaxZoom)
                            val ratio = next / scale
                            val pivot = Offset(centroid.x - size.width / 2f, centroid.y - size.height / 2f)
                            val moved = (offset - pivot) * ratio + pivot + pan
                            scale = next
                            offset = clampOffset(bitmap, size, next, moved)
                        }
                    },
            ) {
                if (image != null && backdrop != null && scale > 0f) {
                    ComposeCanvas(Modifier.fillMaxSize()) {
                        drawBackdrop(backdrop, size)
                        val drawn = Size(bitmap!!.width * scale, bitmap!!.height * scale)
                        val left = (size.width - drawn.width) / 2f + offset.x
                        val top = (size.height - drawn.height) / 2f + offset.y
                        drawImage(
                            image = image,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(image.width, image.height),
                            dstOffset = IntOffset(left.toInt(), top.toInt()),
                            dstSize = IntSize(drawn.width.toInt(), drawn.height.toInt()),
                            filterQuality = FilterQuality.Medium,
                        )
                    }
                }
                if (failure.isNotEmpty()) {
                    Text(failure, Modifier.align(Alignment.Center).padding(24.dp), color = Color.White, textAlign = TextAlign.Center)
                } else if (bitmap == null) {
                    Text("正在读取…", Modifier.align(Alignment.Center), color = Color.White.copy(alpha = 0.7f))
                }
            }
            Text(
                "双指缩放 · 拖动调整位置",
                Modifier.fillMaxWidth().padding(vertical = 14.dp),
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun fitScale(bitmap: Bitmap, frame: Size): Float = minOf(frame.width / bitmap.width, frame.height / bitmap.height)

private fun coverScale(bitmap: Bitmap, frame: Size): Float = maxOf(frame.width / bitmap.width, frame.height / bitmap.height)

private fun clampOffset(bitmap: Bitmap, frame: Size, scale: Float, raw: Offset): Offset {
    val limitX = maxOf(0f, (bitmap.width * scale - frame.width) / 2f)
    val limitY = maxOf(0f, (bitmap.height * scale - frame.height) / 2f)
    return Offset(raw.x.coerceIn(-limitX, limitX), raw.y.coerceIn(-limitY, limitY))
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBackdrop(image: ImageBitmap, frame: Size) {
    val factor = maxOf(frame.width / image.width, frame.height / image.height)
    val width = image.width * factor
    val height = image.height * factor
    drawImage(
        image = image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset(((frame.width - width) / 2f).toInt(), ((frame.height - height) / 2f).toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()),
        filterQuality = FilterQuality.Low,
    )
    drawRect(Color.Black.copy(alpha = 0.35f))
}

private fun blurredThumb(source: Bitmap): Bitmap {
    val width = 48
    val height = maxOf(1, (48f * source.height / source.width).toInt())
    return Bitmap.createScaledBitmap(source, width, height, true)
}

private fun drawCover(canvas: android.graphics.Canvas, source: Bitmap, width: Int, height: Int, paint: Paint) {
    val factor = maxOf(width.toFloat() / source.width, height.toFloat() / source.height)
    val drawWidth = source.width * factor
    val drawHeight = source.height * factor
    val left = (width - drawWidth) / 2f
    val top = (height - drawHeight) / 2f
    canvas.drawBitmap(source, null, RectF(left, top, left + drawWidth, top + drawHeight), paint)
}

private fun bake(context: Context, source: Bitmap, frame: Size, scale: Float, offset: Offset, target: WallpaperTarget): String {
    val width = CropOutputWidth
    val height = maxOf(1, (width * frame.height / frame.width).roundToInt())
    val ratio = width / frame.width
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(output)
    val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    canvas.drawColor(android.graphics.Color.BLACK)
    drawCover(canvas, blurredThumb(source), width, height, smooth)
    canvas.drawColor(0x59000000)
    val drawWidth = source.width * scale * ratio
    val drawHeight = source.height * scale * ratio
    val left = (width - drawWidth) / 2f + offset.x * ratio
    val top = (height - drawHeight) / 2f + offset.y * ratio
    canvas.drawBitmap(source, null, RectF(left, top, left + drawWidth, top + drawHeight), smooth)
    val directory = File(context.filesDir, "wallpapers").apply { mkdirs() }
    val outputFile = File(directory, "${target.fileNamePrefix}-${UUID.randomUUID()}.jpg")
    outputFile.outputStream().use { output.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    output.recycle()
    return Uri.fromFile(outputFile).toString()
}

private fun decodeBitmap(context: Context, uri: Uri): Bitmap {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取这张图片" }
    var sample = 1
    while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > CropDecodeCap) sample *= 2
    val decoded = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 })
    } ?: throw IllegalStateException("无法读取这张图片")
    val degrees = resolver.openInputStream(uri)?.use {
        when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } ?: 0f
    if (degrees == 0f) return decoded
    val matrix = Matrix().apply { postRotate(degrees) }
    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (rotated != decoded) decoded.recycle()
    return rotated
}

private fun IntSize.toSize(): Size = Size(width.toFloat(), height.toFloat())
