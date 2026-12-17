package dev.fishpi.mobile.ui.skins

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.FishPiM3BridgedTheme
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.FishPiThemeColorScheme
import dev.fishpi.mobile.FishPiThemeOption
import dev.fishpi.mobile.FishPiThemeTokens
import dev.fishpi.mobile.compat.skins.*
import dev.fishpi.mobile.toPalette
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.preferences.PrefSection

@Composable
internal fun SkinEditor(option: FishPiThemeOption, copy: Boolean, onSave: (String) -> Result<String>, onClose: () -> Unit) {
    val draft = remember(option, copy) { SkinDraft(option, copy) }
    var name by rememberSaveable(draft.option.key, copy) { mutableStateOf(draft.initialName) }
    var description by rememberSaveable(draft.option.key, copy) { mutableStateOf(option.description) }
    var scheme by rememberSaveable(draft.option.key, copy) { mutableStateOf(option.tokens.colorScheme) }
    var values by rememberSaveable(draft.option.key, copy) { mutableStateOf(ArrayList(skinFields.map { draft.initial(it) })) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val sections = remember { skinFields.groupBy { it.section } }
    var open by remember { mutableStateOf(setOf(sections.keys.first())) }
    val dirty = name != draft.initialName || description != option.description || scheme != option.tokens.colorScheme || skinFields.indices.any { values[it] != draft.initial(skinFields[it]) }
    val result = remember(name, description, scheme, values, draft) {
        runCatching { draft.render(name, description, scheme, skinFields.mapIndexedNotNull { i, field -> if (values[i] == draft.initial(field)) null else field to values[i] }.toMap()) }
    }
    val tokens = result.getOrNull()?.tokens ?: option.tokens
    val context = LocalContext.current
    val exit = { if (preview) preview = false else if (dirty) discard = true else onClose() }
    val save: () -> Unit = {
        result.getOrNull()?.let { onSave(it.rawJson).onSuccess { FishPiNotifier.success("已保存：$name"); onClose() }.onFailure { e -> FishPiNotifier.error(e.message ?: "保存失败") } }
        Unit
    }
    BackHandler(onBack = exit)
    if (discard) KitDialog(
        onDismissRequest = { discard = false },
        title = "放弃未保存的更改？",
        confirmLabel = "放弃",
        dismissLabel = "继续编辑",
        onConfirm = { onClose() },
    ) {
        Text("当前修改尚未保存，返回后会丢失。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
    }
    KitPageColumn(background = Kit.colors.bg) {
        KitTopBar(if (preview) "预览" else if (copy) "创建皮肤副本" else "编辑皮肤", exit)
        if (preview && result.isSuccess) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(Kit.sizes.page)) {
                item { SkinSwatch(tokens, name) }
            }
            EditorBar(
                hint = "预览不会应用到当前外观",
                actions = { KitButton("返回编辑", { preview = false }, Modifier.weight(1f)) },
            )
        } else {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = Kit.sizes.page, vertical = Kit.sizes.item),
                verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
            ) {
                item("hero") {
                    HeroCard(name, description, scheme, tokens) { preview = true }
                }
                item("basic") {
        PrefSection("基本信息") {
                        KitFieldRow("名称") {
                            KitTextField(
                                name,
                                { name = it },
                                singleLine = true,
                                isError = name.isBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        KitHairline()
                        KitFieldRow("说明") {
                            KitTextField(description, { description = it }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
                item("scheme") {
        PrefSection("配色模式") {
                        KitTabRow(
                            options = FishPiThemeColorScheme.entries.map { if (it == FishPiThemeColorScheme.Dark) "深色" else "浅色" },
                            selected = FishPiThemeColorScheme.entries.indexOf(scheme),
                            onSelect = { scheme = FishPiThemeColorScheme.entries[it] },
                        )
                    }
                }
                sections.forEach { (group, fields) ->
                    val expanded = group in open
                    item("group:$group") {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(group, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                                Spacer(Modifier.weight(1f))
                                KitTextAction(if (expanded) "收起" else "展开", { open = if (expanded) open - group else open + group }, compact = true)
                            }
                            if (expanded) {
                                fields.forEachIndexed { index, field ->
                                    if (index > 0) KitHairline()
                                    val i = skinFields.indexOf(field)
                                    val error = if (values[i] == draft.initial(field)) null else field.error(values[i])
                                    KitFieldRow(field.label) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                                            val swatch = if (field.range == null) parseHex(values[i]) else null
                                            if (swatch != null) {
                                                Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(swatch).border(1.dp, Kit.colors.outline.copy(alpha = 0.45f), RoundedCornerShape(6.dp)))
                                            }
                                            KitTextField(
                                                values[i],
                                                { input -> values = ArrayList(values).apply { set(i, input) } },
                                                modifier = Modifier.weight(1f),
                                                singleLine = true,
                                                isError = error != null,
                                                supportingText = error ?: field.range?.let { "${it.start} – ${it.endInclusive}" } ?: "#RRGGBB",
                                                keyboardOptions = KeyboardOptions(keyboardType = if (field.range == null) KeyboardType.Text else KeyboardType.Decimal),
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    "${fields.size} 项 · ${fields.filter { values[skinFields.indexOf(it)] != draft.initial(it) }.size} 项已修改",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Kit.colors.muted,
                                )
                            }
                        }
                    }
                }
                result.exceptionOrNull()?.message?.let { problem ->
                    item("problem") { KitEmpty("草稿无法生成皮肤", problem) }
                }
                item("tail") { Spacer(Modifier.height(KitSpacing.sm)) }
            }
            EditorBar(
                hint = when {
                    dirty -> "有未保存的更改"
                    copy -> "保存后加入皮肤列表，需要时再应用"
                    else -> "保存只更新这个皮肤，不会切换当前外观"
                },
                actions = {
                    KitTextAction("预览", { preview = true }, enabled = result.isSuccess)
                    MoreMenu(
                        onCopy = {
                            result.getOrNull()?.let { current ->
                                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                    .setPrimaryClip(ClipData.newPlainText("FishPi 视觉 JSON", visualJson(current.label, current.description, current.tokens).toString(2)))
                                FishPiNotifier.success("已复制视觉 JSON，不是 .fpt 主题包")
                            }
                        },
                        onReset = {
                            name = draft.initialName
                            description = option.description
                            scheme = option.tokens.colorScheme
                            values = ArrayList(skinFields.map { draft.initial(it) })
                            FishPiNotifier.success("已恢复打开时的值")
                        },
                    )
                    KitButton("保存", save, Modifier.weight(1f), enabled = result.isSuccess)
                },
            )
        }
    }
}

@Composable
private fun HeroCard(name: String, description: String, scheme: FishPiThemeColorScheme, tokens: FishPiThemeTokens, onPreview: () -> Unit) {
    val palette = remember(tokens) { tokens.toPalette() }
    KitPanel(Modifier.fillMaxWidth().clickable(onClick = onPreview)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                Text(
                    name.ifBlank { "未命名皮肤" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    description.ifBlank { "暂无说明" },
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                    maxLines = 2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    KitBadge(if (scheme == FishPiThemeColorScheme.Dark) "深色" else "浅色", tint = Kit.colors.accent)
                    Text("点击预览", style = MaterialTheme.typography.labelSmall, color = Kit.colors.link)
                }
            }
            Row(Modifier.width(72.dp).height(48.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Kit.colors.outline.copy(alpha = 0.4f), RoundedCornerShape(10.dp))) {
                listOf(tokens.colors.primary, tokens.colors.secondary, tokens.colors.accent, tokens.colors.base100).forEach { color ->
                    Box(Modifier.weight(1f).fillMaxHeight().background(color))
                }
            }
        }
    }
}

@Composable
private fun EditorBar(hint: String, actions: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Kit.pageBackground)) {
        KitHairline()
        Text(
            hint,
            Modifier.padding(start = Kit.sizes.page, end = Kit.sizes.page, top = KitSpacing.sm),
            style = MaterialTheme.typography.labelSmall,
            color = Kit.colors.muted,
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
            content = actions,
        )
    }
}

@Composable
private fun MoreMenu(onCopy: () -> Unit, onReset: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        KitIconAction(KitIcons.MoreHoriz, "更多操作", { expanded = true })
        KitDropdownMenu(expanded, { expanded = false }) {
            KitDropdownItem("复制视觉 JSON", onClick = { expanded = false; onCopy() })
            KitDropdownItem("重置为打开时的值", onClick = { expanded = false; onReset() })
        }
    }
}

private fun parseHex(input: String): Color? =
    if (input.trim().matches(Regex("#[0-9a-fA-F]{6}"))) {
        runCatching { Color(android.graphics.Color.parseColor(input.trim())) }.getOrNull()
    } else null

@Composable
internal fun SkinSwatch(tokens: FishPiThemeTokens, title: String) {
    FishPiM3BridgedTheme(palette = tokens.toPalette(), tokens = tokens) {
        KitTheme {
            Column(Modifier.fillMaxWidth().background(Kit.colors.bg).padding(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.section)) {
                KitSectionHeader(title)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Text("会话预览", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                    KitSurface(color = tokens.colors.messageOutgoing, contentColor = tokens.colors.baseContent, shape = MaterialTheme.shapes.medium) {
                        Text("自己发送的消息", Modifier.padding(Kit.sizes.control))
                    }
                    Text("链接与提及", color = Kit.colors.link)
                    Row(Modifier.fillMaxWidth()) {
                        listOf(tokens.colors.primary, tokens.colors.secondary, tokens.colors.accent, tokens.colors.info, tokens.colors.success, tokens.colors.warning, tokens.colors.error).forEach {
                            Box(Modifier.weight(1f).height(KitSpacing.lg).background(it))
                        }
                    }
                }
            }
        }
    }
}


