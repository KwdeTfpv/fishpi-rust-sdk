package dev.fishpi.mobile

import dev.fishpi.mobile.ui.kit.KitIconButton
import dev.fishpi.mobile.ui.kit.KitIcons

import dev.fishpi.mobile.ui.theme.FishPiType
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import dev.fishpi.mobile.compat.auth.CameraFrame
import dev.fishpi.mobile.ui.kit.KitButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

@Composable
fun QrScannerScreen(
    onResult: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var failure by remember { mutableStateOf(false) }
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> hasCameraPerm = granted }

    if (!hasCameraPerm) {
        LaunchedEffect(Unit) { permLauncher.launch(Manifest.permission.CAMERA) }
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            Text("需要相机权限", color = Color.White, modifier = Modifier.align(Alignment.Center))
            KitIconButton(
                KitIcons.Close,
                "关闭",
                onClose,
                modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
                tint = Color.White,
                size = 48.dp,
                iconSize = 28.dp,
            )
        }
        return
    }

    var zoomRatio by remember { mutableFloatStateOf(1f) }
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (failure) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("无法启动相机或识别二维码，请检查相机和权限。", color = Color.White)
                KitButton("重试相机", { failure = false })
                KitButton("关闭", onClose, prominent = false)
            }
            return@Box
        }
        CameraFrame(
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    zoomRatio = (zoomRatio * zoom).coerceIn(1f, 5f)
                }
            },
            onRead = onResult,
            zoom = zoomRatio,
            onFailure = { failure = true },
        )

        // Dim overlay: top + bottom, middle is transparent with border
        Column(modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black.copy(alpha = 0.4f)))
            // Transparent scan area with border
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 48.dp)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .border(2.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            )
            Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black.copy(alpha = 0.4f)))
        }

        // Close
        KitIconButton(
            KitIcons.Close,
            "关闭",
            onClose,
            modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
            tint = Color.White,
            size = 48.dp,
            iconSize = 28.dp,
        )

        // Hint
        Text(
            "将二维码放入框内",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = FishPiType.Size.body, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp).fillMaxWidth(),
        )
    }
}
