package dev.fishpi.mobile.compat.room

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.data.ChatOnlineUser
import dev.fishpi.mobile.feature.chat.RoomPacketState
import dev.fishpi.mobile.feature.redpacket.*
import dev.fishpi.mobile.ui.components.FishPiAvatar
import dev.fishpi.mobile.ui.kit.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RoomPacketForm(state: RoomPacketState, dispatch: (RedPacketAction) -> Unit) {
    val form = state.form
    val catalog = state.types
    val loading = state.catalogLoading
    val status = state.catalogStatus
    var confirm by remember(form, catalog) { mutableStateOf(false) }
    val enabled = !form.isSending
    val types = catalog.keys.toList()
    val labels = catalog.values.map { it.removeSuffix("红包").ifBlank { it } }
    val typeName = catalog[form.type]
    val gesture = form.type == RedPacketTypeRockPaperScissors
    val risky = form.requiresRiskAcceptance
    val directSend = form.directSend
    val validation = RedPacketFormValidator.validate(form)
    val estimate = form.estimateAmounts(validation)
    val (amount, tax) = estimate
    val net = estimate.net
    val summary = buildString {
        append("发放 $amount 积分")
        when {
            form.membershipActive == true -> append("，会员免税费")
            tax == null -> append("，会员状态核验中，税费以服务端为准")
            tax > 0 -> append("，税费 $tax，实际发放 $net 积分")
            else -> append("，实际发放 $net 积分")
        }
    }
    KitPageColumn(background = Kit.colors.bg) {
        KitTopBar("发红包", onBack = { if (enabled) dispatch(RedPacketAction.Dismiss) })
        if (loading || typeName == null) {
            Column(Modifier.padding(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                Text(status.ifBlank { "暂无可用红包类型" }, color = Kit.colors.text)
                if (!loading) KitButton("重新读取", { dispatch(RedPacketAction.RetryCatalog) })
            }
            return@KitPageColumn
        }
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.md),
        ) {
            KitTabRow(labels, types.indexOf(form.type), { dispatch(RedPacketAction.TypeChanged(types[it])) })
            Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                PacketField(
                    label = (if (form.perShare) "每份" else "总额") + (form.balance?.let { "（余额 $it）" } ?: "（积分）"),
                    value = form.money,
                    enabled = enabled,
                    number = true,
                    error = form.moneyError ?: validation.moneyError,
                    modifier = Modifier.weight(1f),
                ) { dispatch(RedPacketAction.MoneyChanged(it)) }
                if (!gesture && form.type != RedPacketTypeSpecify) {
                    PacketField(
                        label = "个数",
                        value = form.count,
                        enabled = enabled,
                        number = true,
                        error = form.countError ?: validation.countError,
                        modifier = Modifier.weight(1f),
                    ) { dispatch(RedPacketAction.CountChanged(it)) }
                }
            }
            PacketField("留言", form.message, enabled, false, validation.messageError) { dispatch(RedPacketAction.MessageChanged(it)) }
            if (form.type == RedPacketTypeSpecify) {
                RoomPacketReceivers(state, enabled, dispatch)
                (form.receiversError ?: validation.receiversError)?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = Kit.colors.danger)
                }
            }
            if (gesture) {
                Text("选择你的出拳", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    listOf("石头", "剪刀", "布").forEachIndexed { i, name ->
                        KitChip(name, form.gesture == i, { dispatch(RedPacketAction.GesturePicked(i)) }, enabled = enabled)
                    }
                }
            }
            KitHairline()
            Text(summary, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
            if (directSend) {
                KitTextAction("恢复发送前提醒", { dispatch(RedPacketAction.RestoreGestureReminder) }, enabled = enabled, compact = true)
            }
        }
        KitButton(
            when {
                !enabled -> "发送中…"
                gesture -> "发送猜拳红包 · ${form.money} 积分"
                else -> "确认红包 · $amount 积分"
            },
            {
                if (directSend) dispatch(RedPacketAction.ConfirmSend(form, acceptLoss = false))
                else confirm = true
            },
            Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm).height(52.dp),
            enabled = enabled && validation.isValid,
        )
        if (confirm) {
            var accepted by remember(form) { mutableStateOf(false) }
            var hideNextTime by remember(form) { mutableStateOf(false) }
            KitDialog(
                onDismissRequest = { confirm = false },
                title = "确认发送${typeName.removeSuffix("红包")}红包？",
                dismissLabel = "返回修改",
                confirmLabel = "发送",
                confirmEnabled = enabled && validation.isValid && (!risky || accepted),
                onConfirm = {
                    confirm = false
                    dispatch(RedPacketAction.ConfirmSend(form, accepted, hideNextTime))
                },
            ) {
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Text("聊天室 · 共 ${validation.count} 份。$summary。")
                    if (gesture) Text("本次出拳：${listOf("石头", "剪刀", "布")[form.gesture]}")
                    if (form.type == RedPacketTypeSpecify) Text("接收人 ID：${form.receivers}")
                    if (form.message.isNotBlank()) Text("留言：${form.message}")
                    if (risky) {
                        Text("发送将扣除你 $amount 积分，领取者可能获得负积分并被扣款。", color = Kit.colors.danger)
                        KitCheckRow(checked = accepted, onCheckedChange = { accepted = it }, label = "我接受本次积分损失风险")
                    }
                    if (gesture && form.canRememberGestureChoice) {
                        KitCheckRow(
                            checked = hideNextTime,
                            onCheckedChange = { hideNextTime = it },
                            label = "以后发送猜拳红包时不再提醒",
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomPacketReceivers(state: RoomPacketState, enabled: Boolean, dispatch: (RedPacketAction) -> Unit) {
    val selected = state.recipients
    val (query, searching, error, matches) = state.search
    PacketField("搜索用户名添加接收人", query, enabled, false, error) { dispatch(RedPacketAction.SearchReceivers(it)) }
    when {
        searching -> Text("搜索中…", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
        error != null -> KitTextAction("重试", { dispatch(RedPacketAction.SearchReceivers(query)) }, enabled = enabled, compact = true)
        matches.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            matches.forEach { user ->
                val checked = user.id in selected
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = enabled) { dispatch(RedPacketAction.ToggleReceiver(user.id)) }.padding(vertical = KitSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                ) {
                    FishPiAvatar(avatarUrl = user.avatarUrl, displayName = user.nickname.ifBlank { user.userName }, contentDescription = user.receiverLabel(), size = 32.dp)
                    Text(user.receiverLabel(), style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text, modifier = Modifier.weight(1f))
                    Text(if (checked) "已选" else "添加", style = MaterialTheme.typography.labelMedium, color = if (checked) Kit.colors.muted else Kit.colors.accent)
                }
            }
        }
        query.isNotBlank() -> Text("没有匹配的用户，仅支持字母、数字、下划线和短横线", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
    }
    if (selected.isNotEmpty()) {
        Text("已选 ${selected.size} 人", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.text)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            selected.forEach { (id, user) ->
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Kit.colors.soft)
                        .clickable(enabled = enabled) { dispatch(RedPacketAction.ToggleReceiver(id)) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FishPiAvatar(avatarUrl = user.avatarUrl, displayName = user.nickname.ifBlank { user.userName }, contentDescription = user.receiverLabel(), size = 20.dp)
                    Text(user.receiverLabel(), style = MaterialTheme.typography.labelMedium, color = Kit.colors.text)
                }
            }
        }
    }
}

private fun ChatOnlineUser.receiverLabel(): String =
    if (nickname.isBlank()) userName else "$nickname($userName)"

@Composable
private fun PacketField(label: String, value: String, enabled: Boolean, number: Boolean, error: String?, modifier: Modifier = Modifier.fillMaxWidth(), change: (String) -> Unit) {
    KitTextField(
        value = value,
        onValueChange = { change(if (number) it.filter(Char::isDigit) else it) },
        modifier = modifier,
        label = label,
        enabled = enabled,
        singleLine = true,
        isError = error != null,
        supportingText = error,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
    )
}
