package dev.fishpi.mobile.ui.plugins.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.compat.plugins.LibraryEntry
import dev.fishpi.mobile.compat.plugins.LibrarySetting
import dev.fishpi.mobile.compat.plugins.PluginLibrary
import dev.fishpi.mobile.compat.plugins.SettingKind
import dev.fishpi.mobile.ui.kit.*
import kotlinx.coroutines.CancellationException

private data class Setting(val key: String, val value: LibrarySetting?)

@Composable
internal fun StoragePage(library: PluginLibrary, entry: LibraryEntry) {
    var entries by remember(entry.file) { mutableStateOf(emptyMap<String, LibrarySetting>()) }
    var loading by remember(entry.file) { mutableStateOf(true) }
    var issue by remember(entry.file) { mutableStateOf<String?>(null) }
    var actionError by remember(entry.file) { mutableStateOf<String?>(null) }
    var revision by remember(entry.file) { mutableIntStateOf(0) }
    var pending by remember(entry.file) { mutableStateOf<Setting?>(null) }
    var removal by remember(entry.file) { mutableStateOf<String?>(null) }
    LaunchedEffect(entry.file, revision) {
        loading = true
        try { entries = library.preferences(entry.file); issue = null } catch (e: CancellationException) { throw e } catch (e: Exception) { issue = e.message ?: "无法读取设置" } finally { loading = false }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
        item {
            KitCard(padding = PaddingValues(Kit.sizes.item), spacing = KitSpacing.xs) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Kit.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("保存后立即写入该插件的独立存储。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            }
        }
        if (actionError != null) item { ErrorNotice(actionError!!) { actionError = null } }
        if (issue != null) item { KitInlineErrorCard("无法读取设置：$issue", { revision++ }) }
        if (loading) item { KitSkeletonList(rows = 3, avatar = false) }
        if (!loading && issue == null && entries.isEmpty()) item { KitEmptyCard("暂无设置项", "此插件尚未写入任何存储键值。") }
        if (!loading && issue == null) {
            items(entries.toList(), key = { it.first }) { (key, value) ->
                SettingCard(key, value, onEdit = { pending = Setting(key, value) }, onDelete = { removal = key })
            }
            item { KitButton("添加设置项", { pending = Setting("", null) }, modifier = Modifier.fillMaxWidth(), prominent = false) }
        }
    }
    removal?.let { key ->
        KitConfirmDialog(
            title = "删除设置项？",
            onDismissRequest = { removal = null },
            confirmLabel = "删除",
            dismissLabel = "取消",
            text = "将从 ${entry.title} 的存储中移除 $key。",
            onConfirm = {
                removal = null
                runCatching { library.forget(entry.file, key) }.onSuccess { revision++ }.onFailure { actionError = it.message ?: "删除失败" }
            },
        )
    }
    pending?.let { slot ->
        key(slot) {
            SettingDialog(
                slot = slot,
                library = library,
                entry = entry,
                existing = entries,
                onDismiss = { pending = null },
                onSaved = { pending = null; revision++ },
            )
        }
    }
}

@Composable
private fun SettingCard(key: String, value: LibrarySetting, onEdit: () -> Unit, onDelete: () -> Unit) {
    KitCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onEdit,
        padding = PaddingValues(start = Kit.sizes.item, end = 4.dp, top = KitSpacing.sm, bottom = KitSpacing.sm),
        spacing = 0.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Text(key, modifier = Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Kit.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    KitBadge(value.kind.label, tint = Kit.colors.muted)
                }
                Text(value.display, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = Kit.colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            KitIconAction(KitIcons.Delete, "删除 $key", onDelete, tint = Kit.colors.danger)
        }
    }
}

@Composable
private fun SettingDialog(
    slot: Setting,
    library: PluginLibrary,
    entry: LibraryEntry,
    existing: Map<String, LibrarySetting>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    var id by remember(slot) { mutableStateOf(slot.key) }
    var draft by remember(slot) { mutableStateOf(slot.value?.display.orEmpty()) }
    var problem by remember(slot) { mutableStateOf<String?>(null) }
    val isNew = slot.value == null
    val kind = slot.value?.kind
    fun save() {
        runCatching {
            val key = if (isNew) id.trim() else slot.key
            require(key.isNotBlank()) { "请输入键名" }
            require(!isNew || key !in existing) { "键名已存在" }
            library.put(entry.file, key, draft, slot.value)
        }.onSuccess { onSaved() }.onFailure { problem = it.message ?: "写入失败" }
    }
    KitDialog(
        onDismissRequest = onDismiss,
        title = if (isNew) "添加设置" else "编辑设置",
        dismissLabel = "取消",
        confirmLabel = "保存",
        confirmEnabled = !isNew || id.isNotBlank(),
        onConfirm = ::save,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
            if (isNew) {
                KitTextField(id, { id = it; problem = null }, label = "键名", singleLine = true)
                KitTextField(
                    draft,
                    { draft = it; problem = null },
                    label = "值（文本或 JSON）",
                    singleLine = false,
                    minLines = 3,
                    maxLines = 8,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    supportingText = "可直接输入文本，或输入有效的 JSON 数字、数组、对象与 true/false。",
                )
            } else {
                KitFieldRow("键名") {
                    Text(slot.key, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Kit.colors.text)
                }
                when (kind) {
                    SettingKind.Null -> Text("该设置项的值为空，不能修改。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                    SettingKind.Flag -> KitSwitchRow(
                        icon = null,
                        title = "布尔值",
                        checked = draft.trim() == "true",
                        onChange = { draft = it.toString(); problem = null },
                        detail = if (draft.trim() == "true") "true" else "false",
                        showDivider = false,
                    )
                    SettingKind.Number -> KitTextField(
                        draft,
                        { draft = it; problem = null },
                        label = "数字",
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    SettingKind.Array, SettingKind.Object -> KitTextField(
                        draft,
                        { draft = it; problem = null },
                        label = kind.label,
                        singleLine = false,
                        minLines = 4,
                        maxLines = 10,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        supportingText = "请输入有效的 JSON ${if (kind == SettingKind.Array) "数组" else "对象"}。",
                    )
                    SettingKind.Text -> KitTextField(
                        draft,
                        { draft = it; problem = null },
                        label = "文本",
                        singleLine = false,
                        minLines = 2,
                        maxLines = 8,
                    )
                    null -> Text("该设置项无法修改。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                }
            }
            problem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Kit.colors.danger) }
        }
    }
}
