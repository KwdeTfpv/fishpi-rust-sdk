package dev.fishpi.mobile.ui.plugins.library

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import dev.fishpi.mobile.compat.plugins.*
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.nav.RouteBackEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
internal fun LibraryPage(library: PluginLibrary, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(emptyList<LibraryEntry>()) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var page by rememberSaveable { mutableStateOf("list") }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var readError by remember { mutableStateOf<String?>(null) }
    var grant by remember { mutableStateOf<Consent?>(null) }
    var uninstall by remember { mutableStateOf<LibraryEntry?>(null) }
    var repair by rememberSaveable { mutableStateOf<String?>(null) }
    var candidate by remember { mutableStateOf<LibraryFile?>(null) }
    val entry = rows.firstOrNull { it.file == selected }
    val listState = rememberLazyListState()
    val detailScroll = key(selected) { rememberScrollState() }
    fun runAction(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { result = "操作失败：${e.message ?: "请重试"}" } finally { busy = false; refresh++ }
        }
    }
    LaunchedEffect(refresh) {
        loading = true
        try { rows = library.entries(); readError = null } catch (e: CancellationException) { throw e } catch (e: Exception) { readError = "读取插件失败：${e.message ?: "未知错误"}" } finally { loading = false }
    }
    fun parent() { if (!busy) when (page) { "detail" -> { page = "list"; selected = null }; "list" -> onBack(); else -> page = if (selected == null) "list" else "detail" } }
    RouteBackEffect(page == "detail" || page == "settings" || busy) { parent() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runAction { candidate = library.file(uri) } else repair = null
    }
    fun pick(name: String?) { repair = name; runCatching { picker.launch(arrayOf("*/*")) }.onFailure { result = "无法打开系统文件选择器" } }
    val title = when (page) { "detail" -> entry?.title ?: "插件详情"; "settings" -> "插件设置"; else -> "插件管理" }
    KitPageColumn(background = Kit.colors.bg) {
        when (page) {
            "docs" -> LibraryDocs(::parent)
            "source" -> selected?.let { name -> key(name) { SourcePage(library, name, { refresh++; parent() }) } }
            else -> {
                KitTopBar(title, ::parent) {
                    if (page != "settings") {
                        KitIconAction(KitIcons.MenuBook, "插件开发文档", { if (!busy) page = "docs" }, Modifier.alpha(if (busy) 0.45f else 1f))
                        KitIconAction(KitIcons.Refresh, "刷新插件状态", { if (!busy) refresh++ }, Modifier.alpha(if (busy) 0.45f else 1f))
                    }
                }
                if (loading) KitSkeletonList(rows = 2, avatar = false)
                if (busy) KitProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
                if (readError != null) MessageRow(readError!!, "重试") { refresh++ }
                if (result != null) MessageRow(result!!, "知道了") { result = null }
                when {
                    page == "list" -> LazyColumn(state = listState, contentPadding = PaddingValues(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
                        item { KitButton("从文件导入插件", { pick(null) }, enabled = !busy) }
                        if (!loading && readError == null && rows.isEmpty()) item { KitEmpty("尚未安装插件", "选择插件文件以查看名称和来源。导入不会自动启用。") }
                        items(rows, key = { it.file }) { row ->
                            KitActionRow(KitIcons.Extension, row.title, listOf(row.file, row.status).joinToString(" · "), onClick = { selected = row.file; page = "detail"; result = null }, enabled = !busy)
                        }
                    }
                    entry == null -> if (!loading) KitEmpty("找不到这个插件", "它可能已经被移除。", "返回列表") { selected = null; page = "list" }
                    page == "settings" -> key(entry.file) { StoragePage(library, entry) }
                    else -> Column(Modifier.verticalScroll(detailScroll).padding(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.section)) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                            KitSectionHeader(entry.title)
                            Text(listOf(entry.version.takeIf(String::isNotBlank)?.let { "v$it" }, entry.author.ifBlank { null }, entry.origin).filterNotNull().joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                            Text(entry.file, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                            Text("状态：${entry.status}")
                            if (entry.scenes.isNotEmpty()) Text("生效场景：${entry.scenes.joinToString("、")}")
                            if (entry.enabled) KitButton("停用插件", { runAction { library.disable(entry.file); result = "已停用 ${entry.title}" } }, enabled = !busy)
                            else KitButton("启用插件", { runAction { grant = library.consent(entry.file) } }, enabled = !busy && entry.readable)
                        }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                            KitActionRow(KitIcons.Code, "查看源码", "阅读、预览或编辑，不会执行代码", onClick = { page = "source" }, enabled = !busy)
                            KitActionRow(KitIcons.Settings, "插件设置", "查看和编辑此插件的存储项", onClick = { page = "settings" }, enabled = !busy)
                            KitActionRow(KitIcons.Refresh, "重新导入", "替换此文件并停用，保留设置", onClick = { pick(entry.file) }, enabled = !busy)
                            KitActionRow(KitIcons.Delete, "卸载插件", "移除文件和该插件的入口", onClick = { uninstall = entry }, enabled = !busy, danger = true, showDivider = false)
                        }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                            KitSectionHeader("运行记录")
                            if (entry.lastEvent > 0) Text("最近活动：${DateFormat.getDateTimeInstance().format(Date(entry.lastEvent))}")
                            if (entry.errors.isEmpty() && entry.calls.isEmpty()) Text("尚无调用或错误记录")
                            entry.errors.asReversed().forEach { Text("错误 · $it", color = MaterialTheme.colorScheme.error) }
                            entry.calls.asReversed().forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
    }
    candidate?.let { file ->
        val target = repair ?: file.name
        val replacing = repair != null || rows.any { it.file == target }
        Confirm(if (replacing) "替换现有插件？" else "导入插件？", "${file.title}\n$target\n${if (replacing) "原文件将被覆盖。" else ""}导入后保持停用，启用前请审阅源码。", if (replacing) "替换" else "导入", { candidate = null; repair = null }) {
            candidate = null; repair = null
            runAction { library.install(target, file.code); selected = target; page = "detail"; result = "已导入，插件尚未启用" }
        }
    }
    grant?.let { consent -> Confirm("允许此插件运行？", "${consent.file}\n插件可以处理当前账号的消息并调用客户端接口，请只运行信任的代码。声明权限：${consent.permissions.joinToString("、").ifBlank { "未声明" }}。", "信任并启用", { grant = null }) {
        grant = null; runAction { library.enable(consent); result = "插件已启用" }
    } }
    uninstall?.let { row -> Confirm("卸载 ${row.title}？", "${row.file} 将从本机移除，菜单和工具栏入口会同时消失。", "卸载", { uninstall = null }) {
        uninstall = null; runAction { library.remove(row.file); selected = null; page = "list"; result = "已卸载 ${row.title}" }
    } }
}

@Composable
internal fun Confirm(title: String, message: String, ok: String, cancel: () -> Unit, action: () -> Unit) {
    KitDialog(onDismissRequest = cancel, title = title, confirmLabel = ok, onConfirm = action) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
    }
}

@Composable
internal fun MessageRow(message: String, label: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page), verticalAlignment = Alignment.CenterVertically) { Text(message, Modifier.weight(1f)); KitTextAction(label, action, compact = true) }
}

