package dev.fishpi.mobile.ui.plugins.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fishpi.mobile.compat.plugins.PluginLibrary
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.nav.RouteBackEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SourcePage(library: PluginLibrary, file: String, leave: () -> Unit) {
    var original by remember(file) { mutableStateOf<String?>(null) }
    var draft by remember(file) { mutableStateOf("") }
    var error by remember(file) { mutableStateOf<String?>(null) }
    var revision by remember(file) { mutableIntStateOf(0) }
    var editing by remember(file) { mutableStateOf(false) }
    var saving by remember(file) { mutableStateOf(false) }
    var discard by remember(file) { mutableStateOf(false) }
    var pendingPermissions by remember(file) { mutableStateOf<List<String>?>(null) }
    var saved by remember(file) { mutableStateOf(false) }
    var enableFailed by remember(file) { mutableStateOf(false) }
    val dirty = original != null && original != draft
    val scope = rememberCoroutineScope()
    LaunchedEffect(file, revision) {
        error = null
        try { val src = library.source(file); original = src; draft = src; enableFailed = false; saved = false } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "无法读取源码" }
    }
    fun back() { if (!saving) { if (dirty) discard = true else leave() } }
    fun requestSave() {
        val permissions = library.permissionsOf(draft)
        if (permissions == null) error = "缺少有效的 FishPiPlugin 元信息，无法保存。"
        else pendingPermissions = permissions
    }
    RouteBackEffect(true, ::back)
    KitTopBar("插件源码", ::back) {
        KitIconAction(KitIcons.FloppyDisk, "保存", ::requestSave, enabled = dirty && !saving)
    }
    if (saving) KitProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
    Column(Modifier.fillMaxSize().padding(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
        val loading = original == null && error == null
        if (loading) {
            KitSkeletonList(rows = 6, avatar = false)
        } else if (original == null) {
            KitErrorCard("读取失败", error, onRetry = { revision++ })
        } else {
            KitCard(padding = PaddingValues(Kit.sizes.item), spacing = KitSpacing.sm) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    KitIconTile(KitIcons.Code, Kit.colors.accent, size = 40.dp, filled = true)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(file, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when {
                                dirty -> "有尚未保存的修改"
                                enableFailed -> "文件已保存，但启用失败，请返回详情重试"
                                saved -> "已保存并启用"
                                else -> "预览模式，不会执行代码"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (enableFailed) Kit.colors.danger else Kit.colors.muted,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    KitChip("预览", !editing, { if (!saving) editing = false })
                    KitChip("编辑", editing, { if (!saving) editing = true })
                }
            }
            error?.let { ErrorNotice(it) { error = null } }
            KitCard(Modifier.weight(1f).fillMaxWidth(), padding = PaddingValues(KitSpacing.md), spacing = 0.dp) {
                if (editing) {
                    KitTextField(
                        draft,
                        { draft = it; saved = false; enableFailed = false; error = null },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        enabled = !saving,
                        maxLines = Int.MAX_VALUE,
                        singleLine = false,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                } else {
                    val lines = remember(draft) { draft.lines() }
                    SelectionContainer(Modifier.fillMaxWidth().weight(1f)) {
                        LazyColumn(Modifier.fillMaxSize()) {
                            itemsIndexed(lines) { index, line ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                                    Text(
                                        (index + 1).toString(),
                                        modifier = Modifier.width(34.dp),
                                        textAlign = TextAlign.End,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = Kit.colors.muted,
                                    )
                                    Text(
                                        line,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 18.sp),
                                        color = if (line.trimStart().startsWith("//")) Kit.colors.link else Kit.colors.onBg,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (discard) KitConfirmDialog(
        title = "放弃未保存的修改？",
        onDismissRequest = { discard = false },
        confirmLabel = "放弃并返回",
        dismissLabel = "继续编辑",
        text = "返回后本次编辑会丢失，磁盘中的源码不会更改。",
        onConfirm = { discard = false; leave() },
    )
    pendingPermissions?.let { permissions ->
        KitDialog(
            onDismissRequest = { pendingPermissions = null },
            title = "保存并启用？",
            dismissLabel = "取消",
            confirmLabel = "保存并启用",
            onConfirm = {
                pendingPermissions = null
                if (!saving) {
                    saving = true; error = null; enableFailed = false
                    scope.launch {
                        try {
                            check(library.source(file) == original) { "磁盘中的文件已更改，未覆盖。请复制当前编辑内容后重新打开。" }
                            library.install(file, draft)
                            original = draft
                            library.enable(file)
                            saved = true; editing = false
                        } catch (e: CancellationException) { throw e } catch (e: Exception) {
                            enableFailed = original == draft
                            error = if (enableFailed) "文件已保存，但启用失败：${e.message ?: "未知错误"}" else "保存失败：${e.message ?: "未能写入文件"}"
                        } finally { saving = false }
                    }
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                Text("新源码会覆盖 $file，并重新启用插件。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                if (permissions.isEmpty()) Text("此插件未声明额外权限。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                else {
                    Text("请确认插件声明的权限：", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                    PermissionRows(permissions)
                }
            }
        }
    }
}
