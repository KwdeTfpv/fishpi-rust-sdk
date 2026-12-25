package dev.fishpi.mobile.compat.auth

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
internal fun CameraFrame(
    modifier: Modifier,
    onRead: (String) -> Unit,
    zoom: Float = 1f,
    onFailure: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val view = remember(context) {
        try { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
        catch (_: Exception) { null }
    }
    if (view == null) {
        LaunchedEffect(Unit) { onFailure() }
        return
    }
    var camera by remember(view, lifecycle) { mutableStateOf<androidx.camera.core.Camera?>(null) }
    LaunchedEffect(camera, zoom) {
        val bound = camera ?: return@LaunchedEffect
        val range = bound.cameraInfo.zoomState.value ?: return@LaunchedEffect
        bound.cameraControl.setZoomRatio(zoom.coerceIn(range.minZoomRatio, range.maxZoomRatio))
    }
    val read by rememberUpdatedState(onRead)
    val failed by rememberUpdatedState(onFailure)
    AndroidView(factory = { view }, modifier = modifier)
    DisposableEffect(view, lifecycle) {
        val live = AtomicBoolean(true); val used = AtomicBoolean(false)
        val main = ContextCompat.getMainExecutor(context)
        val worker = Executors.newSingleThreadExecutor()
        var release: () -> Unit = {}
        fun reject() { if (live.get() && used.compareAndSet(false, true)) failed() }
        try {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (!live.get()) return@addListener
                try {
                    val provider = future.get()
                    val preview = Preview.Builder().build().apply { setSurfaceProvider(view.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    val scan = BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
                    release = {
                        analysis.clearAnalyzer()
                        try { provider.unbind(preview, analysis) } finally { scan.close() }
                    }
                    analysis.setAnalyzer(worker) { frame ->
                        try {
                            val image = frame.image
                            if (image == null || !live.get() || used.get()) frame.close() else {
                                scan.process(InputImage.fromMediaImage(image, frame.imageInfo.rotationDegrees))
                                    .addOnCompleteListener(main) { task ->
                                        frame.close()
                                        if (!live.get() || !lifecycle.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@addOnCompleteListener
                                        if (!task.isSuccessful) reject() else {
                                            val value = task.result.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                            if (value != null && used.compareAndSet(false, true)) read(value)
                                        }
                                    }
                            }
                        } catch (_: Exception) { frame.close(); main.execute { reject() } }
                    }
                    val bound = provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    camera = bound
                    val state = bound.cameraInfo.cameraState
                    val observer = androidx.lifecycle.Observer<androidx.camera.core.CameraState> { current ->
                        if (current.error != null) reject()
                    }
                    val unbind = release
                    release = { state.removeObserver(observer); unbind() }
                    state.observe(lifecycle, observer)
                } catch (_: Exception) { reject() }
            }, main)
        } catch (_: Exception) { reject() }
        onDispose {
            live.set(false)
            camera = null
            try { release() } finally { worker.shutdown() }
        }
    }
}
