package dev.fishpi.mobile.ui.plugins.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    var uninstall by remember { mutableStateOf<LibraryEntry?>(null) }
    var repair by rememberSaveable { mutableStateOf<String?>(null) }
    var candidate by remember { mutableStateOf<LibraryFile?>(null) }
    var permissionTarget by remember { mutableStateOf<LibraryEntry?>(null) }
    var armedFile by rememberSaveable { mutableStateOf<String?>(null) }
    val entry = rows.firstOrNull { it.file == selected }
    val listState = rememberLazyListState()
    fun runAction(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { result = "操作失败：${e.message ?: "请重试"}" } finally { busy = false; refresh++ }
        }
    }
    LaunchedEffect(refresh) {
        loading = true
        try {
            rows = library.entries()
            readError = null
            val armed = armedFile
            if (armed != null) {
                armedFile = null
                val target = rows.firstOrNull { it.file == armed }
                if (target != null && !target.enabled && target.readable) permissionTarget = target
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { readError = "读取插件失败：${e.message ?: "未知错误"}" } finally { loading = false }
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
                        KitIconAction(KitIcons.MenuBook, "插件开发文档", { if (!busy) page = "docs" }, enabled = !busy)
                        KitIconAction(KitIcons.Refresh, "刷新插件状态", { if (!busy) refresh++ }, enabled = !busy)
                    }
                }
                if (busy) KitProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
                when {
                    page == "list" -> LibraryList(
                        rows = rows,
                        loading = loading,
                        busy = busy,
                        readError = readError,
                        result = result,
                        listState = listState,
                        onImport = { pick(null) },
                        onRetry = { refresh++ },
                        onDismiss = { result = null },
                        onOpen = { row -> selected = row.file; page = "detail"; result = null },
                    )
                    entry == null -> Box(Modifier.fillMaxSize().padding(Kit.sizes.page)) {
                        if (loading) KitSkeletonList(rows = 3, avatar = false)
                        else KitEmptyCard("找不到这个插件", "它可能已经被移除。", "返回列表") { selected = null; page = "list" }
                    }
                    page == "settings" -> key(entry.file) { StoragePage(library, entry) }
                    else -> key(entry.file) {
                        LibraryDetail(
                            entry = entry,
                            busy = busy,
                            readError = readError,
                            result = result,
                            onRetry = { refresh++ },
                            onDismiss = { result = null },
                            onEnable = { permissionTarget = entry },
                            onDisable = { runAction { library.disable(entry.file); result = "已停用 ${entry.title}" } },
                            onSource = { page = "source" },
                            onSettings = { page = "settings" },
                            onReimport = { pick(entry.file) },
                            onUninstall = { uninstall = entry },
                        )
                    }
                }
            }
        }
    }
    candidate?.let { file ->
        val existing = rows.firstOrNull { it.file == file.name }
        val target = repair ?: existing?.file ?: file.name
        val replacing = repair != null || rows.any { it.file == target }
        ImportDialog(
            file = file,
            target = target,
            replacing = replacing,
            onDismiss = { candidate = null; repair = null },
            onConfirm = {
                candidate = null; repair = null
                runAction {
                    library.install(target, file.code)
                    selected = target; page = "detail"; armedFile = target
                    result = "已导入 ${file.title}，确认权限后启用"
                }
            },
        )
    }
    uninstall?.let { row ->
        UninstallDialog(
            row = row,
            onDismiss = { uninstall = null },
            onConfirm = {
                uninstall = null
                runAction { library.remove(row.file); selected = null; page = "list"; result = "已卸载 ${row.title}" }
            },
        )
    }
    permissionTarget?.let { target ->
        PermissionDialog(
            entry = target,
            busy = busy,
            onDismiss = {
                permissionTarget = null
                result = "已取消启用，${target.title} 仍处于停用状态"
            },
            onConfirm = {
                permissionTarget = null
                runAction { library.enable(target.file); result = "已启用 ${target.title}" }
            },
        )
    }
}

@Composable
private fun LibraryList(
    rows: List<LibraryEntry>,
    loading: Boolean,
    busy: Boolean,
    readError: String?,
    result: String?,
    listState: LazyListState,
    onImport: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onOpen: (LibraryEntry) -> Unit,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Kit.sizes.page),
        verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
    ) {
        if (readError != null) item { KitInlineErrorCard(readError, onRetry) }
        if (result != null) item { KitDismissibleMessage(result, onDismiss) }
        item { KitButton("从文件导入插件", onImport, modifier = Modifier.fillMaxWidth(), enabled = !busy) }
        when {
            loading -> item { KitSkeletonList(rows = 3, avatar = true) }
            readError != null -> Unit
            rows.isEmpty() -> item { KitEmptyCard("尚未安装插件", "从本机选择插件文件导入。导入后不会自动启用，需要确认权限后手动启用。") }
            else -> {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        KitStatPill("全部插件", rows.size.toString(), Modifier.weight(1f))
                        KitStatPill("已启用", rows.count { it.enabled }.toString(), Modifier.weight(1f))
                    }
                }
                items(rows, key = { it.file }) { row -> PluginCard(row) { onOpen(row) } }
            }
        }
    }
}

@Composable
private fun LibraryDetail(
    entry: LibraryEntry,
    busy: Boolean,
    readError: String?,
    result: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onSource: () -> Unit,
    onSettings: () -> Unit,
    onReimport: () -> Unit,
    onUninstall: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Kit.sizes.page),
        verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
    ) {
        if (readError != null) KitInlineErrorCard(readError, onRetry)
        if (result != null) KitDismissibleMessage(result, onDismiss)
        KitCard(spacing = KitSpacing.md) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                KitIconTile(KitIcons.Extension, if (entry.enabled) Kit.colors.accent else Kit.colors.muted, size = 56.dp, filled = true)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = metaLine(entry)
                    if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    KitBadge(entry.status.label, tint = statusTint(entry.status), filled = entry.status == LibraryStatus.Running)
                }
            }
            if (entry.status == LibraryStatus.Broken) {
                Text("文件损坏或缺少元信息，无法启用。可重新导入覆盖该文件。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.danger)
            }
            if (entry.enabled) {
                KitButton("停用插件", onDisable, modifier = Modifier.fillMaxWidth(), enabled = !busy, prominent = false)
                Text("停用后，插件提供的菜单、工具栏和场景能力立即失效。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            } else {
                KitButton("启用插件", onEnable, modifier = Modifier.fillMaxWidth(), enabled = !busy && entry.readable)
                Text(
                    if (!entry.readable) "文件损坏或缺少元信息，修复前无法启用。" else "启用前需要确认插件声明的权限。",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!entry.readable) Kit.colors.danger else Kit.colors.muted,
                )
            }
        }
        KitCard(spacing = KitSpacing.md) {
            KitSectionHeader("插件信息")
            InfoRow("文件", entry.file)
            InfoRow("版本", entry.version.ifBlank { "未声明" })
            InfoRow("作者", entry.author.ifBlank { "未声明" })
            InfoRow("来源", entry.origin)
            InfoRow("生效场景", entry.scenes.joinToString("、") { sceneLabel(it) }.ifBlank { "未声明" })
        }
        KitCard(spacing = KitSpacing.md) {
            KitSectionHeader("声明权限")
            if (entry.permissionLabels.isEmpty()) {
                Text("未声明额外权限。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            } else {
                Text("启用后，插件可在其声明的场景中调用以下能力。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                PermissionRows(entry.permissionLabels)
            }
        }
        KitCard(padding = PaddingValues(horizontal = Kit.sizes.item, vertical = KitSpacing.sm), spacing = KitSpacing.xs) {
            KitSectionHeader("管理")
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                KitActionRow(KitIcons.Code, "查看源码", "阅读、预览或编辑，保存后需重新确认启用", onClick = onSource, enabled = !busy)
                KitActionRow(KitIcons.Settings, "插件设置", "查看和编辑此插件的存储项", onClick = onSettings, enabled = !busy)
                KitActionRow(KitIcons.Refresh, "重新导入", "选择新文件覆盖当前插件，导入后需重新确认启用", onClick = onReimport, enabled = !busy)
                KitActionRow(KitIcons.Delete, "卸载插件", "移除文件和该插件的菜单、工具栏入口", onClick = onUninstall, enabled = !busy, danger = true, showDivider = false)
            }
        }
        RuntimeCard(entry)
    }
}

@Composable
private fun PluginCard(row: LibraryEntry, onClick: () -> Unit) {
    KitCard(
        onClick = onClick,
        padding = PaddingValues(horizontal = Kit.sizes.item, vertical = KitSpacing.md),
        spacing = 0.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
            KitIconTile(KitIcons.Extension, if (row.enabled) Kit.colors.accent else Kit.colors.muted, size = 44.dp, filled = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(row.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = metaLine(row)
                if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    KitBadge(row.status.label, tint = statusTint(row.status), filled = row.status == LibraryStatus.Running)
                    if (row.permissionLabels.isNotEmpty()) KitBadge("${row.permissionLabels.size} 项权限", tint = Kit.colors.muted)
                }
            }
            Icon(KitIcons.KeyboardArrowRight, contentDescription = null, tint = Kit.colors.muted, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun RuntimeCard(entry: LibraryEntry) {
    KitCard(spacing = KitSpacing.md) {
        KitSectionHeader("运行记录")
        if (entry.lastEvent > 0) InfoRow("最近活动", DateFormat.getDateTimeInstance().format(Date(entry.lastEvent)))
        if (entry.errors.isEmpty() && entry.calls.isEmpty()) {
            Text("尚无调用或错误记录。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        }
        entry.errors.asReversed().forEach { error ->
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitBadge("错误", tint = Kit.colors.danger)
                Text(error, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Kit.colors.danger)
            }
        }
        entry.calls.asReversed().forEach { call ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Text(call.method, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Kit.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    KitBadge(if (call.ok) "成功" else "失败", tint = if (call.ok) Kit.colors.success else Kit.colors.danger)
                }
                Text(
                    buildString {
                        append(call.durationMs).append(" ms")
                        call.error?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (call.ok) Kit.colors.muted else Kit.colors.danger,
                )
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, modifier = Modifier.width(76.dp), style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
        Text(value, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
    }
}

@Composable
internal fun PermissionRows(labels: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        labels.forEach { label ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitIconTile(KitIcons.CheckCircle, Kit.colors.accent, size = 20.dp)
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
            }
        }
    }
}

@Composable
internal fun ErrorNotice(message: String, onClose: () -> Unit) {
    KitCard(padding = PaddingValues(horizontal = Kit.sizes.item, vertical = KitSpacing.md), spacing = 0.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Kit.colors.danger)
            KitTextAction("关闭", onClose, compact = true)
        }
    }
}

@Composable
private fun ImportDialog(
    file: LibraryFile,
    target: String,
    replacing: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    KitDialog(
        onDismissRequest = onDismiss,
        title = if (replacing) "替换现有插件？" else "导入插件？",
        dismissLabel = "取消",
        confirmLabel = if (replacing) "替换" else "导入",
        onConfirm = onConfirm,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            Text(file.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Kit.colors.text)
            Text(target, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            Text(
                if (replacing) "原文件将被覆盖，现有启用状态会解除。导入后不会自动启用，需重新确认权限。"
                else "文件将保存到本机。导入后不会自动启用，需在详情页确认权限并启用。",
                style = MaterialTheme.typography.bodyMedium,
                color = Kit.colors.text,
            )
        }
    }
}

@Composable
private fun UninstallDialog(row: LibraryEntry, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    KitDialog(
        onDismissRequest = onDismiss,
        title = "卸载 ${row.title}？",
        dismissLabel = "取消",
        confirmLabel = "卸载",
        onConfirm = onConfirm,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            Text(row.file, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            Text("插件文件将从本机移除，菜单和工具栏入口会同时消失。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
        }
    }
}

@Composable
private fun PermissionDialog(entry: LibraryEntry, busy: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    KitDialog(
        onDismissRequest = onDismiss,
        title = "启用 ${entry.title}？",
        dismissLabel = "暂不启用",
        confirmLabel = "同意并启用",
        confirmEnabled = !busy,
        onConfirm = onConfirm,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
            Text("启用后，插件可在声明的场景中运行。请确认以下权限：", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
            if (entry.permissionLabels.isEmpty()) Text("此插件未声明额外权限。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            else PermissionRows(entry.permissionLabels)
            if (entry.scenes.isNotEmpty()) Text("生效场景：${entry.scenes.joinToString("、") { sceneLabel(it) }}", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        }
    }
}

@Composable
private fun statusTint(status: LibraryStatus): Color = when (status) {
    LibraryStatus.Running -> Kit.colors.success
    LibraryStatus.Waiting, LibraryStatus.Loading -> Kit.colors.accent
    LibraryStatus.Error, LibraryStatus.Broken -> Kit.colors.danger
    LibraryStatus.Disabled, LibraryStatus.Stopped -> Kit.colors.muted
}

private fun metaLine(entry: LibraryEntry): String = listOfNotNull(
    entry.version.takeIf { it.isNotBlank() }?.let { "v$it" },
    entry.author.takeIf { it.isNotBlank() },
    entry.origin,
).joinToString(" · ")
