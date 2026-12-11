package dev.fishpi.mobile.compat.room

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.shared.message.QuickReactionOptions
import dev.fishpi.mobile.shared.message.native.MessageActionAnchor
import dev.fishpi.mobile.shared.message.ui.MessageActionGroup
import dev.fishpi.mobile.shared.message.ui.MessageActionSpec
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.motion.FishPiMotion

@Composable
internal fun RoomMessageTools(message: ChatRoomMessage, anchor: MessageActionAnchor?, actions: List<MessageActionSpec>, onReaction: (String) -> Unit, onDismiss: () -> Unit) {
    var confirm by remember(message.oId) { mutableStateOf<MessageActionSpec?>(null) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val enter by animateFloatAsState(if (shown) 1f else 0f, animationSpec = FishPiMotion.tweenMedium(FishPiMotion.easingDecelerate), label = "message-menu-enter")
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
        KitSurface(
            modifier = Modifier
                .width(KitSpacing.touch * 6)
                .graphicsLayer {
                    alpha = enter
                    val scale = 0.94f + 0.06f * enter
                    scaleX = scale
                    scaleY = scale
                },
            shape = MaterialTheme.shapes.large,
            color = Kit.colors.surface,
            contentColor = Kit.colors.text,
            border = BorderStroke(1.dp, Kit.colors.outline.copy(alpha = 0.5f)),
            shadowElevation = KitSpacing.sm,
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = KitSpacing.xs, vertical = KitSpacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QuickReactionOptions.forEach { reaction ->
                        KitChip(reaction.emoji, message.currentUserReaction == reaction.value, { onDismiss(); onReaction(reaction.value) })
                    }
                }
                KitHairline()
                val scrollGroups = listOf(MessageActionGroup.Primary, MessageActionGroup.Media, MessageActionGroup.Extra)
                    .mapNotNull { group -> actions.filter { it.group == group }.takeIf { it.isNotEmpty() } }
                val dangerActions = actions.filter { it.group == MessageActionGroup.Danger }
                if (scrollGroups.isNotEmpty()) {
                    Column(Modifier.heightIn(max = KitSpacing.touch * 7).verticalScroll(rememberScrollState()).padding(vertical = KitSpacing.xs)) {
                        scrollGroups.forEachIndexed { index, group ->
                            if (index > 0) KitHairline(startIndent = 44.dp)
                            group.forEach { action ->
                                ActionRow(action) {
                                    onDismiss()
                                    action.onClick()
                                }
                            }
                        }
                    }
                }
                if (dangerActions.isNotEmpty()) {
                    KitHairline(startIndent = 44.dp)
                    Column(Modifier.padding(vertical = KitSpacing.xs)) {
                        dangerActions.forEach { action ->
                            ActionRow(action) { confirm = action }
                        }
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
        ) {
            action.confirmText?.let { text ->
                Text(text, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            }
        }
    }
}

@Composable
private fun ActionRow(action: MessageActionSpec, onPick: () -> Unit) {
    val ink = when {
        !action.enabled -> Kit.colors.muted.copy(alpha = 0.6f)
        action.danger -> Kit.colors.danger
        else -> Kit.colors.text
    }
    val tint = when {
        !action.enabled -> ink
        action.danger -> Kit.colors.danger
        else -> Kit.colors.accent
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = KitSpacing.touch)
            .clip(RoundedCornerShape(KitSpacing.sm))
            .clickable(enabled = action.enabled, role = Role.Button, onClick = onPick)
            .padding(horizontal = KitSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
    ) {
        Icon(action.icon, contentDescription = null, modifier = Modifier.size(KitSpacing.lg), tint = tint)
        Text(action.label, style = MaterialTheme.typography.bodyLarge, color = ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
