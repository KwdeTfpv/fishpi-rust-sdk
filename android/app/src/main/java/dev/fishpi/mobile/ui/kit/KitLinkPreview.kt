package dev.fishpi.mobile.ui.kit

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun linkPreviewFill(): Color = Kit.colors.raised

@Composable
internal fun linkPreviewBorder(): Color = Kit.colors.outline.copy(alpha = 0.26f)

internal fun linkHostOf(url: String): String {
    val host = Uri.parse(url).host.orEmpty().removePrefix("www.")
    return host.ifBlank { url }
}

internal fun linkPathOf(url: String): String {
    val parsed = Uri.parse(url)
    val path = parsed.path.orEmpty().trim('/')
    val query = parsed.query.orEmpty()
    return when {
        path.isBlank() -> query
        query.isBlank() -> path
        else -> "$path?$query"
    }
}

internal fun compactLinkAddress(url: String): String =
    url.removePrefix("https://").removePrefix("http://").removeSuffix("/")

@Composable
internal fun KitLinkPreview(label: String, title: String, description: String, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(Kit.sizes.control)
    Surface(
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = KitSpacing.touch)
            .semantics { contentDescription = listOf(label, title, description).filter(String::isNotBlank).joinToString("，") },
        shape = shape,
        color = linkPreviewFill(),
        border = BorderStroke(1.dp, linkPreviewBorder()),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = KitSpacing.md, vertical = KitSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            Icon(KitIcons.Link, contentDescription = null, modifier = Modifier.size(16.dp), tint = Kit.colors.link)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                if (title.isNotBlank()) {
                    Text(
                        title,
                        color = Kit.colors.text,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Default),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = if (description.isBlank()) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (description.isNotBlank()) {
                    Text(description, color = Kit.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    label,
                    color = Kit.colors.link,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Default),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(KitIcons.ArrowSquareOut, contentDescription = null, modifier = Modifier.size(14.dp), tint = Kit.colors.muted)
        }
    }
}
