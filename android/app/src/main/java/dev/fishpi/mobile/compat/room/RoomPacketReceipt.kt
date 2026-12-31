package dev.fishpi.mobile.compat.room

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.feature.redpacket.*
import dev.fishpi.mobile.ui.components.FishPiAvatar
import dev.fishpi.mobile.ui.kit.*
import kotlin.math.abs

@Composable
internal fun RoomPacketRiskPrompt(onConfirm: (hideWarning: Boolean) -> Unit, onDismiss: () -> Unit) {
    var hideWarning by remember { mutableStateOf(false) }
    KitDialog(
        onDismissRequest = onDismiss,
        title = "领取心跳红包",
        dismissLabel = "取消",
        confirmLabel = "继续领取",
        onConfirm = { onConfirm(hideWarning) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            Text("心跳红包可能领取负积分并扣款，确认领取吗？", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
            KitCheckRow(checked = hideWarning, onCheckedChange = { hideWarning = it }, label = "不再提示")
        }
    }
}

@Composable
internal fun RoomPacketReceipt(
    state: RedPacketResultUiModel,
    claimStatus: String,
    loading: Boolean,
    detailError: String?,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val own = state.who.firstOrNull { it.isSelf(state) }
    val luckyIndex = state.luckyIndex
    val soldOut = state.finished || state.count > 0L && state.got >= state.count
    val rockPaperScissors = state.packetType == RedPacketTypeRockPaperScissors
    val isSender = state.senderId.isNotBlank() && state.senderId == state.selfUserId
    val ownGesture = own?.gesture?.let { value -> RedPacketGestureOptions.firstOrNull { it.value == value } }
    val senderGesture = state.senderGesture?.let { value -> RedPacketGestureOptions.firstOrNull { it.value == value } }
    KitPageColumn(background = Kit.colors.bg) {
        Box(Modifier.fillMaxWidth().statusBarsPadding()) { KitTopBar("红包详情", onBack = onBack) }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = Kit.sizes.page, end = Kit.sizes.page, top = KitSpacing.sm, bottom = Kit.sizes.page),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            item {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        FishPiAvatar(state.senderAvatar, state.senderDisplayName, "发送者", size = 32.dp)
                        Text(
                            state.senderDisplayName.ifBlank { "鱼派用户" },
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Kit.colors.muted,
                            maxLines = 1,
                        )
                    }
                    Text(
                        state.message.ifBlank { state.packetMessage }.ifBlank { DefaultRedPacketMessage },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Kit.colors.text,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (own != null) {
                        Text(
                            if (rockPaperScissors && ownGesture != null && rpsOutcome(own.outcome).isNotBlank()) {
                                "你出${ownGesture.emoji}${ownGesture.label} · ${rpsOutcome(own.outcome)} ${abs(own.userMoney)} 积分"
                            } else {
                                "你抢到了 ${own.userMoney} 积分"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (own.userMoney < 0L) Kit.colors.danger else Kit.colors.accent,
                        )
                    } else if (claimStatus.isNotBlank()) {
                        Text(claimStatus, style = MaterialTheme.typography.titleMedium, color = Kit.colors.text)
                    } else if (rockPaperScissors && isSender) {
                        val text = senderGesture?.let { "你出${it.emoji}${it.label}" } ?: if (soldOut) "已经被抢光啦" else ""
                        if (text.isNotBlank()) {
                            Text(
                                text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Kit.colors.muted,
                            )
                        }
                    } else if (soldOut) {
                        Text(
                            "已经被抢光啦",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Kit.colors.muted,
                        )
                    }
                }
            }
            item { KitHairline() }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("领取记录", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                    if (!loading && detailError == null) {
                        Text("${state.got}/${state.count}", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                    }
                }
            }
            if (loading) {
                item { KitInlineLoading("正在加载领取记录…") }
            } else if (detailError != null) {
                item { KitInlineErrorCard(detailError, onRetry) }
            } else if (state.who.isEmpty()) {
                item { KitEmpty("暂无领取记录") }
            } else {
                itemsIndexed(state.who) { index, record ->
                    val gesture = record.gesture?.let { g -> RedPacketGestureOptions.firstOrNull { it.value == g } }
                    val amountText = "${record.userMoney} 积分"
                    val amountTint = if (record.userMoney < 0L) Kit.colors.danger else Kit.colors.accent
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        FishPiAvatar(record.avatar, record.userName, "领取人", size = 32.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                record.displayName.ifBlank { "鱼派用户" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (record.isSelf(state)) Kit.colors.accent else Kit.colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (index == luckyIndex) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Icon(Icons.Rounded.EmojiEvents, contentDescription = "运气王", tint = Kit.colors.warm, modifier = Modifier.size(14.dp))
                                    Text("运气王", style = MaterialTheme.typography.labelSmall, color = Kit.colors.warm)
                                }
                            }
                            if (gesture != null) {
                                val outcomeText = rpsOutcome(record.outcome)
                                Text(
                                    buildString {
                                        append("出 ")
                                        append(gesture.emoji)
                                        append(gesture.label)
                                        if (outcomeText.isNotBlank()) {
                                            append(" · ")
                                            append(outcomeText)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Kit.colors.muted,
                                )
                            }
                            val claimedAt = claimTimeText(record.time)
                            if (claimedAt.isNotBlank()) Text(claimedAt, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                        }
                        Text(amountText, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = amountTint)
                    }
                    KitHairline(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private fun RedPacketGotUiModel.isSelf(state: RedPacketResultUiModel): Boolean =
    userId.isNotBlank() && userId == state.selfUserId || userName.isNotBlank() && userName.equals(state.selfUsername, true)

private fun rpsOutcome(outcome: String): String = when (outcome) {
    "win" -> "赢了"
    "lose" -> "输了"
    "tie" -> "平局"
    else -> ""
}

private fun claimTimeText(value: String): String {
    val millis = value.toLongOrNull() ?: return ""
    val zone = java.time.ZoneId.systemDefault()
    val time = java.time.Instant.ofEpochMilli(millis).atZone(zone)
    val today = java.time.LocalDate.now(zone)
    val clock = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")
    return when (time.toLocalDate()) {
        today -> time.format(clock)
        today.minusDays(1) -> "昨天 ${time.format(clock)}"
        else -> time.format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm:ss"))
    }
}

