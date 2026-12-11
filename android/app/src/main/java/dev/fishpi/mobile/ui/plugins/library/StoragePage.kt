package dev.fishpi.mobile.ui.plugins.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import dev.fishpi.mobile.compat.plugins.LibraryEntry
import dev.fishpi.mobile.compat.plugins.LibrarySetting
import dev.fishpi.mobile.compat.plugins.PluginLibrary
import dev.fishpi.mobile.ui.kit.*

private data class Setting(val key: String, val value: LibrarySetting?)

@Composable
internal fun StoragePage(library: PluginLibrary, entry: LibraryEntry) {
    var entries by remember(entry.file) { mutableStateOf(emptyMap<String, LibrarySetting>()) }
    var issue by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<Setting?>(null) }
    var removal by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(entry.file, revision) { runCatching { library.preferences(entry.file) }.onSuccess { entries = it; issue = null }.onFailure { issue = it.message ?: "无法读取设置" } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
        item { KitListSection(entry.title, Modifier.fillMaxWidth()) { Text("保存后立即写入该插件的独立存储。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted) } }
        if (issue != null) item { KitEmpty("设置不可用", issue, "重试") { revision++ } }
        if (entries.isEmpty() && issue == null) item { KitEmpty("暂无设置项") }
        items(entries.toList(), key = { it.first }) { (key, value) ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitSectionHeader(key, actionLabel = "删除", onAction = { removal = key })
                KitActionRow(icon = null, title = value.kind.label, detail = value.raw, onClick = { pending = Setting(key, value) }, showDivider = false)
            }
        }
        item { KitButton("添加设置项", { pending = Setting("", null) }, enabled = issue == null) }
    }
    removal?.let { key -> Confirm("删除设置项？", "将从 ${entry.title} 的存储中移除 $key。", "删除", { removal = null }) {
        runCatching { library.forget(entry.file, key) }.onSuccess { revision++ }.onFailure { issue = it.message ?: "删除失败" }; removal = null
    } }
    pending?.let { slot -> key(slot) {
        var id by remember { mutableStateOf(slot.key) }
        var draft by remember { mutableStateOf(slot.value?.display.orEmpty()) }
        var problem by remember { mutableStateOf<String?>(null) }
        fun save() {
            runCatching {
                val key = if (slot.value == null) id.trim() else slot.key
                require(key.isNotBlank()) { "请输入键名" }
                require(slot.value != null || key !in entries) { "键名已存在" }
                library.put(entry.file, key, draft, slot.value)
            }.onSuccess { pending = null; revision++ }.onFailure { problem = it.message ?: "写入失败" }
        }
        KitDialog(onDismissRequest = { pending = null }, title = if (slot.value == null) "添加设置" else "编辑设置", confirmLabel = "保存", confirmEnabled = id.isNotBlank(), onConfirm = ::save) {
            Column(verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
                KitTextField(id, { id = it; problem = null }, enabled = slot.value == null, singleLine = true, label = "键名")
                KitTextField(draft, { draft = it; problem = null }, maxLines = 8, label = if (slot.value == null) "文本或 JSON" else slot.value.kind.label)
                problem?.let { Text(it, color = Kit.colors.danger) }
            }
        }
    } }
}

