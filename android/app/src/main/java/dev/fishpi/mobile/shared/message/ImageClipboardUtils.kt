package dev.fishpi.mobile.shared.message

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import dev.fishpi.mobile.ui.media.withSharedImage

internal suspend fun Context.copyImageToClipboard(imageUrl: String): Uri = withSharedImage(imageUrl) { uri ->
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    grantUriPermission("android", uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    clipboard.setPrimaryClip(ClipData.newUri(contentResolver, "图片", uri))
    uri
}
