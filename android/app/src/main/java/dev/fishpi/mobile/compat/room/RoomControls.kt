package dev.fishpi.mobile.compat.room

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fishpi.mobile.LocalAppSession
import dev.fishpi.mobile.data.ChatFilterConfig
import dev.fishpi.mobile.data.ChatOnlineUser
import dev.fishpi.mobile.data.RoomMessagesNative
import dev.fishpi.mobile.data.mapObjects
import dev.fishpi.mobile.data.read
import dev.fishpi.mobile.data.roomBody
import dev.fishpi.mobile.feature.redpacket.*
import dev.fishpi.mobile.ui.components.FishPiAvatar
import dev.fishpi.mobile.ui.kit.*
import kotlinx.coroutines.delay

@Composable
private fun RoomPage(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    dev.fishpi.mobile.ui.components.FishPiFullScreenDialog(onDismissRequest = onDismiss, background = Kit.colors.bg) {
        KitPageColumn {
            KitTopBar(title, onBack = onDismiss)
            content()
        }
    }
}

@Composable
internal fun RoomOnline(onlineCount: Int, users: List<ChatOnlineUser>, onDismiss: () -> Unit, onOpenUser: (String) -> Unit) {
    RoomPage("在线用户 · $onlineCount", onDismiss) {
        var query by remember { mutableStateOf("") }
        val results = users.distinctBy { it.userName }.filter { it.userName.contains(query.trim(), true) }
        KitTextField(query, { query = it }, Modifier.padding(horizontal = Kit.sizes.page), label = "查找用户名", singleLine = true)
        LazyColumn(contentPadding = PaddingValues(Kit.sizes.page)) {
            if (results.isEmpty()) item { KitEmpty(if (users.isEmpty()) "正在等待在线名单同步" else "没有匹配的用户") }
            items(results, key = { it.userName }) { user ->
                Row(Modifier.fillMaxWidth().clickable { onDismiss(); onOpenUser(user.userName) }.heightIn(min = KitSpacing.touch), horizontalArrangement = Arrangement.spacedBy(KitSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                    FishPiAvatar(user.avatarUrl, user.userName, user.userName, size = KitSpacing.top - KitSpacing.lg)
                    Text(user.userName, color = Kit.colors.text)
                }
                KitHairline()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RoomFilters(config: ChatFilterConfig, onSave: (ChatFilterConfig) -> Unit, onDismiss: () -> Unit) {
    var clear by remember { mutableStateOf(false) }
    val total = config.blockedUsers.size + config.blockedKeywords.size + config.blockedPrefixKeywords.size + config.blockedRegex.size
    RoomPage("聊天室过滤", onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(Kit.colors.accent.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KitIcons.VisibilityOff, null, tint = Kit.colors.accent, modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("只影响本机显示", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                        Text(
                            if (total == 0) "还没有过滤规则" else "$total 条规则生效中",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    KitBadge(if (total == 0) "未设置" else total.toString(), if (total == 0) Kit.colors.muted else Kit.colors.accent, filled = total > 0)
                }
                Text(
                    "命中的消息不会消失，会收进聊天室右上角“更多 → 已屏蔽的消息”，可随时查看。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
            }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                Text("显示与输入", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                KitSwitchRow(KitIcons.Person, "显示头像", config.showAvatars, { onSave(config.copy(showAvatars = it)) })
                KitSwitchRow(KitIcons.Send, "回车发送", config.sendOnEnter, { onSave(config.copy(sendOnEnter = it)) }, showDivider = false)
            }

            RuleSection(
                icon = KitIcons.Person,
                title = "屏蔽用户",
                detail = "按用户名精确匹配，不区分大小写",
                rules = config.blockedUsers,
                placeholder = "输入用户名",
                regex = false,
            ) { onSave(config.copy(blockedUsers = it)) }
            RuleSection(
                icon = KitIcons.Tag,
                title = "关键词",
                detail = "消息包含任一关键词就隐藏",
                rules = config.blockedKeywords,
                placeholder = "输入关键词",
                regex = false,
            ) { onSave(config.copy(blockedKeywords = it)) }
            RuleSection(
                icon = KitIcons.Chat,
                title = "开头关键词",
                detail = "仅匹配消息开头，适合口令与刷屏",
                rules = config.blockedPrefixKeywords,
                placeholder = "输入开头词",
                regex = false,
            ) { onSave(config.copy(blockedPrefixKeywords = it)) }
            RuleSection(
                icon = KitIcons.Code,
                title = "正则表达式",
                detail = "整条消息参与匹配，语法错误不会保存",
                rules = config.blockedRegex,
                placeholder = "输入正则",
                regex = true,
            ) { onSave(config.copy(blockedRegex = it)) }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitActionRow(
                    icon = KitIcons.Delete,
                    title = "清空全部规则",
                    detail = "删除后聊天室恢复默认显示",
                    onClick = { clear = true },
                    enabled = total > 0,
                    danger = true,
                    showDivider = false,
                )
            }
        }
    }
    if (clear) {
        KitDialog(
            onDismissRequest = { clear = false },
            title = "清空所有过滤规则？",
            actions = {
                KitTextAction("取消", { clear = false }, compact = true)
                KitTextAction("清空", {
                    onSave(config.copy(blockedUsers = emptyList(), blockedKeywords = emptyList(), blockedPrefixKeywords = emptyList(), blockedRegex = emptyList()))
                    clear = false
                }, compact = true, tint = Kit.colors.danger)
            },
        ) {
            Text("被屏蔽的消息会重新出现在聊天室，显示设置保留。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleSection(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    rules: List<String>,
    placeholder: String,
    regex: Boolean,
    onSave: (List<String>) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    var issue by remember { mutableStateOf<String?>(null) }
    fun add() {
        val value = draft.trim()
        if (value.isEmpty()) return
        issue = when {
            regex && runCatching { Regex(value) }.isFailure -> "正则表达式无效"
            rules.any { it.equals(value, ignoreCase = !regex) } -> "规则已存在"
            else -> null
        }
        if (issue == null) {
            onSave(rules + value)
            draft = ""
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(Kit.colors.accent.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = Kit.colors.accent, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(detail, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
            }
            KitBadge(rules.size.toString(), if (rules.isEmpty()) Kit.colors.muted else Kit.colors.accent)
        }
        if (rules.isEmpty()) {
            Text("还没有添加${title}规则", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted, modifier = Modifier.padding(vertical = 2.dp))
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(KitSpacing.xs),
            ) {
                rules.forEach { rule ->
                    val shape = RoundedCornerShape(KitSpacing.md)
                    Row(
                        Modifier
                            .clip(shape)
                            .background(Kit.colors.soft)
                            .border(1.dp, Kit.colors.outline.copy(alpha = 0.45f), shape)
                            .padding(start = KitSpacing.sm, end = 2.dp)
                            .heightIn(min = 30.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(rule, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                        Box(Modifier.minimumInteractiveComponentSize(), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(24.dp).clip(CircleShape).clickable(onClickLabel = "移除 $rule") { onSave(rules - rule) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KitIcons.Close, "移除 $rule", tint = Kit.colors.muted, modifier = Modifier.size(12.dp))
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            KitTextField(
                draft, { draft = it; issue = null },
                Modifier.weight(1f),
                placeholder = placeholder,
                singleLine = true,
            )
            KitTextAction("添加", { add() }, enabled = draft.isNotBlank(), compact = true)
        }
        issue?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Kit.colors.danger) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RoomPacketForm(form: RedPacketFormState, dispatch: (RedPacketAction) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val enabled = !form.isSending
    val types = listOf(RedPacketTypeRandom, RedPacketTypeAverage, RedPacketTypeSpecify, RedPacketTypeHeartbeat, RedPacketTypeRockPaperScissors)
    val labels = listOf("拼手气", "均分", "专属", "心跳", "猜拳")
    val typeName = labels[types.indexOf(form.type).coerceAtLeast(0)]
    val gesture = form.type == RedPacketTypeRockPaperScissors
    val validation = RedPacketFormValidator.validate(form)
    val amount = form.money.toIntOrNull()?.toLong() ?: 0
    val member = form.membershipActive == true
    val taxRate = if (gesture) 15 else 3
    val tax = if (member || !form.membershipKnown) 0L else (amount * taxRate + 99) / 100
    val net = (amount - tax).coerceAtLeast(0)
    val summary = buildString {
        append("发放 $amount 积分")
        when {
            member -> append("，会员免税费")
            !form.membershipKnown -> append("，会员状态核验中，税费以服务端为准")
            tax > 0 -> append("，税费 $tax，实际发放 $net 积分")
            else -> append("，实际发放 $net 积分")
        }
    }
    KitPageColumn(background = Kit.colors.bg) {
        KitTopBar("发红包", onBack = { if (enabled) dispatch(RedPacketAction.Dismiss) })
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
                    label = if (form.balance != null) "金额（余额 ${form.balance}）" else "金额（积分）",
                    value = form.money,
                    enabled = enabled,
                    number = true,
                    error = form.moneyError ?: validation.moneyError,
                    modifier = Modifier.weight(1f),
                ) { dispatch(RedPacketAction.MoneyChanged(it)) }
                if (!gesture) {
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
            PacketField("留言", form.message, enabled, false, null) { dispatch(RedPacketAction.MessageChanged(it)) }
            if (form.type == RedPacketTypeSpecify) {
                RoomPacketReceivers(form, enabled, dispatch)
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
        }
        KitButton(
            when {
                !enabled -> "发送中…"
                gesture -> "发送猜拳红包 · ${form.money} 积分"
                else -> "确认红包 · ${form.money} 积分"
            },
            {
                if (gesture) dispatch(RedPacketAction.SendClicked) else confirm = true
            },
            Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm).height(52.dp),
            enabled = enabled && validation.isValid,
        )
        if (confirm && !gesture) KitDialog(
            onDismissRequest = { confirm = false },
            title = "确认发送${typeName}红包？",
            dismissLabel = "返回修改",
            confirmLabel = "发送",
            confirmEnabled = enabled && validation.isValid,
            onConfirm = { confirm = false; dispatch(RedPacketAction.SendClicked) },
        ) {
            Text(
                buildString {
                    append("红包金额：${form.money} 积分")
                    if (member) append("，会员免税费。") else if (!form.membershipKnown) append("，会员状态待核验，最终税费以服务端为准。") else append("，税费 $tax 积分（发送后自动扣除）。")
                    append("实际发放 $net 积分，共 ${validation.count ?: 0} 个。")
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomPacketReceivers(form: RedPacketFormState, enabled: Boolean, dispatch: (RedPacketAction) -> Unit) {
    val session = LocalAppSession.current
    var query by remember { mutableStateOf("") }
    var matches by remember { mutableStateOf<List<ChatOnlineUser>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Map<String, ChatOnlineUser>>(emptyMap()) }
    val selfId = session.user.userId
    LaunchedEffect(query) {
        val prefix = query.trim()
        if (prefix.isEmpty()) {
            matches = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(250)
        matches = runCatching {
            RoomMessagesNative::mentions.read(session.handle, roomBody("prefix" to prefix))
                .getJSONArray("list")
                .mapObjects { ChatOnlineUser(userName = it.optString("name"), avatarUrl = it.optString("avatar"), id = it.optString("id"), nickname = it.optString("nickname")) }
                .filter { it.id.isNotBlank() && it.id != selfId }
        }.getOrDefault(emptyList())
        searching = false
    }
    val selected = form.receivers.split(Regex("[\\s,，]+")).filter(String::isNotBlank).distinct()
    fun toggle(user: ChatOnlineUser) {
        val adding = user.id !in selected
        picked = picked + (user.id to user)
        val next = if (adding) selected + user.id else selected - user.id
        dispatch(RedPacketAction.ReceiversChanged(next.joinToString(" ")))
        if (adding) query = ""
    }
    PacketField("搜索用户名添加接收人", query, enabled, false, null) { query = it }
    when {
        searching -> Text("搜索中…", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
        matches.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            matches.take(10).forEach { user ->
                val checked = user.id in selected
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = enabled) { toggle(user) }.padding(vertical = KitSpacing.xs),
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
            selected.forEach { id ->
                val user = picked[id]
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Kit.colors.soft)
                        .clickable(enabled = enabled) { dispatch(RedPacketAction.ReceiversChanged((selected - id).joinToString(" "))) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (user != null) FishPiAvatar(avatarUrl = user.avatarUrl, displayName = user.nickname.ifBlank { user.userName }, contentDescription = user.receiverLabel(), size = 20.dp)
                    Text(user?.receiverLabel() ?: "已选用户", style = MaterialTheme.typography.labelMedium, color = Kit.colors.text)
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

