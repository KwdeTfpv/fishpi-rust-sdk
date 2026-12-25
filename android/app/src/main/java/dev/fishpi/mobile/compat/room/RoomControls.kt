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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.LocalAppSession
import dev.fishpi.mobile.data.ChatFilterConfig
import dev.fishpi.mobile.data.ChatOnlineUser
import dev.fishpi.mobile.data.RoomMessagesNative
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.data.mapObjects
import dev.fishpi.mobile.data.read
import dev.fishpi.mobile.data.roomBody
import dev.fishpi.mobile.feature.redpacket.*
import dev.fishpi.mobile.ui.components.FishPiAvatar
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.preferences.PrefSection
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
    var editing by remember { mutableStateOf<RuleKind?>(null) }
    val total = config.blockedUsers.size + config.blockedKeywords.size + config.blockedPrefixKeywords.size + config.blockedRegex.size
    RoomPage("聊天室过滤", onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.lg),
        ) {
            PrefSection("过滤规则") {
                RuleKind.entries.forEachIndexed { index, kind ->
                    val count = config.rulesFor(kind).size
                    KitActionRow(kind.icon, kind.title, if (count == 0) "未设置" else "$count 条", { editing = kind }, showDivider = index < RuleKind.entries.lastIndex)
                }
            }
            PrefSection("维护") {
                KitActionRow(KitIcons.Delete, "清空全部规则", "删除后聊天室恢复默认显示", { clear = true }, enabled = total > 0, danger = true, showDivider = false)
            }
        }
    }
    editing?.let { kind ->
        RuleEditor(kind, config.rulesFor(kind), { editing = null }) { rules -> onSave(config.withRules(kind, rules)) }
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
private fun RuleEditor(kind: RuleKind, rules: List<String>, close: () -> Unit, save: (List<String>) -> Unit) {
    var draft by remember { mutableStateOf("") }
    var issue by remember { mutableStateOf<String?>(null) }
    fun add() {
        val value = draft.trim()
        if (value.isEmpty()) return
        issue = when {
            kind == RuleKind.Regex && runCatching { Regex(value) }.isFailure -> "正则表达式无效"
            rules.any { it.equals(value, ignoreCase = kind != RuleKind.Regex) } -> "规则已存在"
            else -> null
        }
        if (issue == null) {
            save(rules + value)
            draft = ""
        }
    }
    KitDialog(onDismissRequest = close, title = kind.title, actions = { KitTextAction("完成", close, compact = true) }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            KitTextField(draft, { draft = it; issue = null }, Modifier.weight(1f), placeholder = kind.placeholder, singleLine = true)
            KitTextAction("添加", { add() }, enabled = draft.isNotBlank(), compact = true)
        }
        issue?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Kit.colors.danger) }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            if (rules.isEmpty()) item { Text("还没有规则", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted) }
            items(rules) { rule -> RuleChip(rule) { save(rules - rule) } }
        }
    }
}

@Composable
private fun RuleChip(rule: String, remove: () -> Unit) {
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
                Modifier.size(24.dp).clip(CircleShape).clickable(onClickLabel = "移除 $rule") { remove() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KitIcons.Close, "移除 $rule", tint = Kit.colors.muted, modifier = Modifier.size(12.dp))
            }
        }
    }
}

private enum class RuleKind(val title: String, val placeholder: String, val icon: ImageVector) {
    Users("屏蔽用户", "输入用户名", KitIcons.Person),
    Keywords("关键词", "输入关键词", KitIcons.Tag),
    Prefix("开头关键词", "输入开头词", KitIcons.Chat),
    Regex("正则表达式", "输入正则", KitIcons.Code),
}

private fun ChatFilterConfig.rulesFor(kind: RuleKind): List<String> = when (kind) {
    RuleKind.Users -> blockedUsers
    RuleKind.Keywords -> blockedKeywords
    RuleKind.Prefix -> blockedPrefixKeywords
    RuleKind.Regex -> blockedRegex
}

private fun ChatFilterConfig.withRules(kind: RuleKind, rules: List<String>): ChatFilterConfig = when (kind) {
    RuleKind.Users -> copy(blockedUsers = rules)
    RuleKind.Keywords -> copy(blockedKeywords = rules)
    RuleKind.Prefix -> copy(blockedPrefixKeywords = rules)
    RuleKind.Regex -> copy(blockedRegex = rules)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RoomPacketForm(form: RedPacketFormState, catalog: Map<String, String>, loading: Boolean, status: String, dispatch: (RedPacketAction) -> Unit) {
    val session = LocalAppSession.current
    val userId = session.user.userId
    val context = LocalContext.current.applicationContext
    val store = remember(context) { SessionStore(context) }
    var reminderHidden by remember(store, session.handle, userId) {
        mutableStateOf(store.gestureSendReminderHidden(userId))
    }
    fun setReminderHidden(hidden: Boolean) {
        store.setGestureSendReminderHidden(userId, hidden)
        reminderHidden = hidden
    }
    var confirm by remember(session.handle, userId, form, catalog) { mutableStateOf(false) }
    val enabled = !form.isSending
    val types = catalog.keys.toList()
    val labels = catalog.values.map { it.removeSuffix("红包").ifBlank { it } }
    val typeName = catalog[form.type]
    val gesture = form.type == RedPacketTypeRockPaperScissors
    val risky = gesture || form.type == RedPacketTypeHeartbeat
    val directSend = gesture && reminderHidden
    val validation = RedPacketFormValidator.validate(form)
    val unit = validation.money?.toLong() ?: 0L
    val perShare = form.type == RedPacketTypeSpecify || form.type == RedPacketTypeAverage
    val multiplier = if (perShare) validation.count?.takeIf { it in 1..100 } ?: 0 else 1
    val amount = unit * multiplier
    val member = form.membershipActive == true
    val taxRate = when { gesture -> 15; form.type == RedPacketTypeSpecify -> 1; else -> 3 }
    val tax = if (member || !form.membershipKnown) 0L else (unit * taxRate + 99) / 100 * multiplier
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
                    label = (if (perShare) "每份" else "总额") + (form.balance?.let { "（余额 $it）" } ?: "（积分）"),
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
            if (directSend) {
                KitTextAction("恢复发送前提醒", { setReminderHidden(false) }, enabled = enabled, compact = true)
            }
        }
        KitButton(
            when {
                !enabled -> "发送中…"
                gesture -> "发送猜拳红包 · ${form.money} 积分"
                else -> "确认红包 · $amount 积分"
            },
            {
                if (directSend) dispatch(RedPacketAction.ConfirmSend(form, acceptLoss = true))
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
                    if (gesture && accepted && hideNextTime) setReminderHidden(true)
                    dispatch(RedPacketAction.ConfirmSend(form, accepted))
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
                    if (gesture && userId.isNotBlank()) {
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
