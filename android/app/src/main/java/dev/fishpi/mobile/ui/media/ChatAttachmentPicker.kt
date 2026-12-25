package dev.fishpi.mobile.ui.media

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import dev.fishpi.mobile.data.AttachmentUploadQueue
import dev.fishpi.mobile.data.account.AccountRepository
import dev.fishpi.mobile.utils.createCacheFile
import java.io.File
import java.util.UUID

internal class ChatAttachmentPicker(
    private val openGalleryAction: () -> Unit,
    private val openCameraAction: () -> Unit,
    private val openFileAction: () -> Unit,
) {
    fun openGallery() = openGalleryAction()
    fun openCamera() = openCameraAction()
    fun openFile() = openFileAction()
}

@Composable
internal fun rememberChatAttachmentPicker(
    onPicked: (uri: Uri, isVideo: Boolean) -> Unit,
    onError: (String) -> Unit,
    draftKey: String = "room",
    restoring: Boolean = false,
): ChatAttachmentPicker {
    val context = LocalContext.current
    val accounts = AccountRepository.get(context.applicationContext).accounts
    val queue = AttachmentUploadQueue.shared(context.applicationContext)
    val picked by rememberUpdatedState(onPicked)
    val failed by rememberUpdatedState(onError)
    val draft by rememberUpdatedState(draftKey)
    val route = rememberSaveable { UUID.randomUUID().toString() }
    var owner by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraName by rememberSaveable { mutableStateOf<String?>(null) }
    var captured by rememberSaveable { mutableStateOf(false) }
    fun currentOwner(): String {
        val id = accounts.value.current?.user?.userId
        check(!id.isNullOrBlank()) { "登录状态失效，请重新登录" }
        return "$id:$route:$draft"
    }
    fun checkDraft() = check(owner == currentOwner()) { "账号或草稿已变化，请重新选择附件" }
    fun cameraUri(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    fun finish() {
        val name = cameraName
        cameraName = null
        owner = null
        captured = false
        if (name != null && name.matches(Regex("fishpi-camera-[A-Za-z0-9_-]+\\.jpg"))) {
            val file = File(File(context.cacheDir, "chat_uploads"), name)
            if (!runCatching { queue.ownsCamera(cameraUri(file)) }.getOrDefault(false)) runCatching { file.delete() }
        }
    }
    fun guarded(block: () -> Unit) {
        try { block() }
        catch (e: Exception) {
            finish()
            failed(when (e) {
                is SecurityException -> "无法访问附件，请检查权限后重新选择"
                is IllegalStateException -> e.message ?: "无法添加附件，请重新选择"
                else -> "无法打开或读取附件，请重新选择"
            })
        }
    }
    fun launchPicker(block: () -> Unit) {
        if (owner != null) return
        guarded { owner = currentOwner(); block() }
    }
    fun receive(uri: Uri?) = guarded {
        if (uri != null) {
            checkDraft()
            check(AttachmentUploadQueue.isUploadUri(context, uri, allowCamera = false)) { "附件来源无效，请重新选择" }
            picked(uri, context.contentResolver.getType(uri).orEmpty().startsWith("video/"))
        }
        finish()
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { receive(it) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { receive(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) captured = true else finish()
    }
    LaunchedEffect(captured, restoring, draftKey) {
        if (!captured || restoring) return@LaunchedEffect
        guarded {
            checkDraft()
            val name = checkNotNull(cameraName) { "未找到拍照记录，请重新拍摄" }
            val file = File(File(context.cacheDir, "chat_uploads"), name)
            check(file.isFile && file.length() > 0) { "照片为空或已失效，请重新拍摄" }
            val uri = cameraUri(file)
            check(AttachmentUploadQueue.isUploadUri(context, uri, allowCamera = true)) { "照片地址无效，请重新拍摄" }
            if (!queue.ownsCamera(uri)) picked(uri, false)
            check(queue.ownsCamera(uri)) { "未能将照片添加到当前草稿，请重新拍摄" }
            finish()
        }
    }
    fun capture() {
        checkDraft()
        val file = context.createCacheFile("chat_uploads", "camera", "jpg")
        cameraName = file.name
        camera.launch(cameraUri(file))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        guarded { check(granted) { "需要相机权限才能拍照" }; capture() }
    }
    return remember(context, route) {
        ChatAttachmentPicker(
            openGalleryAction = { launchPicker { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) } },
            openCameraAction = {
                launchPicker {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) capture()
                    else permission.launch(Manifest.permission.CAMERA)
                }
            },
            openFileAction = { launchPicker { files.launch(arrayOf("*/*")) } },
        )
    }
}
