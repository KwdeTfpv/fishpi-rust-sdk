package dev.fishpi.mobile.ui.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun KitLoadingCard(title: String) {
    KitCard {
        Box(
            Modifier.fillMaxWidth().height(180.dp),
            contentAlignment = Alignment.Center,
        ) { KitBrandLoading(title) }
    }
}

@Composable
internal fun KitErrorCard(title: String, detail: String?, onRetry: () -> Unit) {
    KitCard {
        KitEmpty(title, detail, "重试", onRetry)
    }
}

@Composable
internal fun KitEmptyCard(
    title: String,
    detail: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    KitCard {
        KitEmpty(title, detail, actionLabel, onAction)
    }
}

@Composable
internal fun KitInlineLoading(label: String) {
    Text(
        label,
        modifier = Modifier.fillMaxWidth().padding(vertical = KitSpacing.sm),
        style = MaterialTheme.typography.bodySmall,
        color = Kit.colors.muted,
    )
}

@Composable
internal fun KitInlineErrorCard(message: String, onRetry: () -> Unit) {
    KitCard(
        padding = PaddingValues(horizontal = Kit.sizes.item, vertical = KitSpacing.md),
        spacing = 0.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = Kit.colors.danger,
            )
            KitTextAction("重试", onClick = onRetry, compact = true)
        }
    }
}

@Composable
internal fun KitDismissibleMessage(message: String, onClose: () -> Unit) {
    KitCard(
        padding = PaddingValues(horizontal = Kit.sizes.item, vertical = KitSpacing.md),
        spacing = 0.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = Kit.colors.text,
            )
            KitTextAction("关闭", onClick = onClose, compact = true)
        }
    }
}

@Composable
internal fun KitReviewLine(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = Kit.colors.muted,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = Kit.colors.text,
        )
    }
}
