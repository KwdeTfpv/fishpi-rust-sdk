package dev.fishpi.mobile.compat.room

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.shared.message.QuickReactionOptions
import dev.fishpi.mobile.shared.message.native.MessageActionAnchor
import dev.fishpi.mobile.shared.message.ui.MessageActionSpec
import dev.fishpi.mobile.ui.kit.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RoomMessageTools(message: ChatRoomMessage, anchor: MessageActionAnchor?, actions: List<MessageActionSpec>, onReaction: (String) -> Unit, onDismiss: () -> Unit) {
    var confirm by remember(message.oId) { mutableStateOf<MessageActionSpec?>(null) }
    var reactionsOpen by remember(message.oId) { mutableStateOf(false) }
    val position = remember(anchor) { object : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
            val rect = anchor?.rectInWindow
            val width = popupContentSize.width
            val height = popupContentSize.height
            val x = if (rect == null) (windowSize.width - width) / 2 else if (anchor.isMine) rect.right - width else rect.left
            val y = if (rect == null) (windowSize.height - height) / 2 else if (rect.top >= height) rect.top - height else rect.bottom
            return IntOffset(x.coerceIn(0, (windowSize.width - width).coerceAtLeast(0)), y.coerceIn(0, (windowSize.height - height).coerceAtLeast(0)))
        }
    } }
    Popup(position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        KitSurface(modifier = Modifier.widthIn(max = KitSpacing.touch * 6).heightIn(max = KitSpacing.touch * 7), shape = MaterialTheme.shapes.large, color = Kit.colors.surface, contentColor = Kit.colors.text, tonalElevation = KitSpacing.xs, shadowElevation = KitSpacing.xs) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(KitSpacing.sm), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                KitSurface(onClick = { reactionsOpen = !reactionsOpen }, shape = RoundedCornerShape(KitSpacing.sm), color = Kit.colors.soft) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = KitSpacing.sm, vertical = KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (reactionsOpen) "收起表情" else "表情回应", style = MaterialTheme.typography.labelLarge, color = Kit.colors.accent)
                        Spacer(Modifier.weight(1f))
                        Text(if (reactionsOpen) "−" else "+", style = MaterialTheme.typography.titleMedium, color = Kit.colors.accent)
                    }
                }
                if (reactionsOpen) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                        QuickReactionOptions.forEach { reaction ->
                            KitChip(reaction.emoji, message.currentUserReaction == reaction.value, { onDismiss(); onReaction(reaction.value) })
                        }
                    }
                }
                KitHairline()
                actions.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                        row.forEach { action ->
                            KitSurface(
                                onClick = { if (action.danger) confirm = action else { onDismiss(); action.onClick() } },
                                enabled = action.enabled,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(KitSpacing.md),
                                color = if (action.danger) Kit.colors.danger.copy(alpha = 0.10f) else Kit.colors.soft,
                                contentColor = if (action.danger) Kit.colors.danger else Kit.colors.text,
                            ) {
                                Column(Modifier.padding(vertical = KitSpacing.sm, horizontal = KitSpacing.xs), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(action.icon, null, Modifier.size(KitSpacing.lg), tint = if (action.danger) Kit.colors.danger else Kit.colors.accent)
                                    Spacer(Modifier.height(KitSpacing.xs))
                                    Text(action.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
    confirm?.let { action ->
        KitDialog(
            onDismissRequest = { confirm = null },
            title = "确认${action.label}这条消息？",
            actions = {
                KitTextAction("取消", { confirm = null }, compact = true)
                KitTextAction(action.label, { onDismiss(); action.onClick() }, compact = true, tint = if (action.danger) Kit.colors.danger else Kit.colors.accent)
            },
        ) {}
    }
}

@Composable
internal fun RoomPaidText(
    title: String,
    cost: String?,
    value: String,
    limit: Int,
    enabled: Boolean,
    error: String?,
    onChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    ready: Boolean = true,
    confirmLabel: String = "发送",
    costLabel: String = "本次消耗",
    hint: String? = null,
) {
    KitDialog(
        onDismissRequest = { if (enabled) onDismiss() },
        title = title,
        dismissLabel = "取消",
        confirmLabel = confirmLabel,
        confirmEnabled = enabled && ready && value.isNotBlank(),
        onConfirm = onConfirm,
    ) {
        if (cost != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Kit.sizes.control))
                    .background(Kit.colors.soft)
                    .padding(horizontal = KitSpacing.md, vertical = KitSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(costLabel, style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, modifier = Modifier.weight(1f))
                Text(cost, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        }
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            KitTextField(
                value = value,
                onValueChange = { onChange(it.take(limit)) },
                enabled = enabled,
                label = "内容",
                isError = error != null,
                supportingText = error,
            )
            Text(
                "${value.length}/$limit",
                style = MaterialTheme.typography.labelSmall,
                color = if (value.length >= limit) Kit.colors.danger else Kit.colors.muted,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}
