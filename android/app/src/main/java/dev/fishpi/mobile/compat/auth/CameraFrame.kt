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
internal fun CameraFrame(modifier: Modifier, onRead: (String) -> Unit, onFailure: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val view = remember(context) { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val read by rememberUpdatedState(onRead)
    val failed by rememberUpdatedState(onFailure)
    AndroidView(factory = { view }, modifier = modifier)
    DisposableEffect(view, lifecycle) {
        val live = AtomicBoolean(true); val used = AtomicBoolean(false)
        val main = ContextCompat.getMainExecutor(context)
        val worker = Executors.newSingleThreadExecutor()
        val preview = Preview.Builder().build().apply { setSurfaceProvider(view.surfaceProvider) }
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        val scan = BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        fun reject() { if (live.get() && used.compareAndSet(false, true)) failed() }
        future.addListener({
            if (live.get()) try {
                provider = future.get()
                analysis.setAnalyzer(worker) { frame ->
                    val image = frame.image
                    if (image == null || !live.get() || used.get()) frame.close() else try {
                        scan.process(InputImage.fromMediaImage(image, frame.imageInfo.rotationDegrees))
                            .addOnSuccessListener(main) { codes ->
                                val value = codes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                if (value != null && live.get() && used.compareAndSet(false, true)) read(value)
                            }.addOnFailureListener(main) { reject() }.addOnCompleteListener { frame.close() }
                    } catch (_: Exception) { frame.close(); main.execute { reject() } }
                }
                provider?.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (_: Exception) { reject() }
        }, main)
        onDispose {
            live.set(false); analysis.clearAnalyzer(); provider?.unbind(preview, analysis); scan.close(); worker.shutdown()
        }
    }
}
