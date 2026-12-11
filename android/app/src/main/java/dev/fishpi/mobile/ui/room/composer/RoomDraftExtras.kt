package dev.fishpi.mobile.ui.room.composer

import dev.fishpi.mobile.ui.kit.KitIconButton
import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.fishpi.mobile.ui.content.DraftThumbnail

import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitSpacing

@Composable
internal fun DraftReference(label: String, cancelLabel: String, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = KitSpacing.md, vertical = KitSpacing.xs)
        .background(Kit.colors.quote, MaterialTheme.shapes.small).padding(start = KitSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Kit.colors.text,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        KitIconButton(KitIcons.Close, cancelLabel, onCancel, size = 36.dp, iconSize = 18.dp, tint = Kit.colors.muted)
    }
}

@Composable
internal fun DraftThumbnailStrip(attachments: List<DraftThumbnail>, onPreview: (Int) -> Unit, onRetry: (Int) -> Unit, onRemove: (Int) -> Unit) {
    val loader = rememberFishPiImageLoader()


    LazyRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm), contentPadding = PaddingValues(horizontal = KitSpacing.sm)) {
        items(attachments, key = { it.uploadId }) { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val preview = Modifier.size(KitSpacing.touch).clickable {
                    onPreview(a.index)
                }
                if (a.isVideo) Box(preview, contentAlignment = Alignment.Center) { Text("视频", style = MaterialTheme.typography.labelMedium) }
                else AsyncImage(model = a.uri, imageLoader = loader, contentDescription = "附件 ${a.index}", modifier = preview)
                Text(a.statusLabel, modifier = Modifier.widthIn(max = KitSpacing.touch * 3), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                if (a.canRetry) KitIconButton(KitIcons.Refresh, "重试附件 ${a.index}", { onRetry(a.index) }, size = 36.dp, iconSize = 18.dp)
                KitIconButton(KitIcons.Close, "移除附件 ${a.index}", { onRemove(a.index) }, size = 36.dp, iconSize = 18.dp)
            }
        }
    }
}
