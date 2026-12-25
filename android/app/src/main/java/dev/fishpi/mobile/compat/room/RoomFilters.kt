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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.data.ChatFilterConfig
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.preferences.PrefSection

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RoomFilters(config: ChatFilterConfig, onSave: (ChatFilterConfig) -> Unit, onDismiss: () -> Unit) {
    var clear by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<RuleKind?>(null) }
    val total = config.blockedUsers.size + config.blockedKeywords.size + config.blockedPrefixKeywords.size + config.blockedRegex.size
    RoomPage("消息屏蔽", onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.lg),
        ) {
            Text("匹配任一规则的消息会被隐藏，即使命中提醒关键词也不会通知。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
            PrefSection("屏蔽规则") {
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
            title = "清空所有屏蔽规则？",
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
    Keywords("屏蔽关键词", "输入要屏蔽的关键词", KitIcons.Tag),
    Prefix("屏蔽开头词", "输入要屏蔽的消息开头", KitIcons.Chat),
    Regex("正则屏蔽", "输入正则表达式", KitIcons.Code),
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
