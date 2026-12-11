package dev.fishpi.mobile.ui.plugins.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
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
    var confirmSave by remember(file) { mutableStateOf(false) }
    var saved by remember(file) { mutableStateOf(false) }
    val dirty = original != null && original != draft
    val scope = rememberCoroutineScope()
    LaunchedEffect(file, revision) {
        error = null
        try { val src = library.source(file); original = src; draft = src } catch (e: CancellationException) { throw e } catch(e: Exception) { error = e.message ?: "无法读取源码" }
    }
    fun back() { if (!saving) { if (dirty) discard = true else leave() } }
    RouteBackEffect(true, ::back)
    KitTopBar("插件源码", ::back) { KitIconAction(KitIcons.FloppyDisk, "保存", { confirmSave = true }, enabled = dirty && !saving) }
    Column(Modifier.fillMaxSize().padding(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            KitSectionHeader(file)
            if (original != null) Text(when { dirty -> "有尚未保存的修改"; saved -> "已保存，需回到详情重新启用"; else -> "只显示源码，不会执行" }, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        }
        if (original == null && error == null || saving) KitProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
        error?.let { if (original == null) KitEmpty("读取失败", it, "重试") { revision++ } else KitEmpty("保存失败", it) }
        if (original != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
                KitChip("预览", !editing, { editing = false }); KitChip("编辑", editing, { editing = true })
            }
            if (editing) KitTextField(draft, { draft = it; saved = false; error = null }, modifier = Modifier.fillMaxSize(), enabled = !saving, label = "JavaScript 源码", maxLines = Int.MAX_VALUE, textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            else {
                val lines = remember(draft) { draft.lines() }
                val horizontal = rememberScrollState()
                SelectionContainer {
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                        itemsIndexed(lines) { index, line ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                                Text((index + 1).toString(), style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                                Text(line, Modifier.horizontalScroll(horizontal), softWrap = false, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = if (line.trimStart().startsWith("//")) Kit.colors.link else Kit.colors.onBg)
                            }
                        }
                    }
                }
            }
        }
    }
    if (discard) KitDialog(onDismissRequest = { discard = false }, title = "放弃未保存的修改？", confirmLabel = "放弃并返回", dismissLabel = "继续编辑", onConfirm = { discard = false; leave() }) {
        Text("返回后本次编辑会丢失，磁盘中的源码不会更改。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
    }
    if (confirmSave) Confirm("保存此版本？", "新源码会覆盖 $file，旧版本的运行许可将失效，插件将停用。", "保存并停用", { confirmSave = false }) {
        confirmSave = false; saving = true; error = null
        scope.launch {
            try { check(library.source(file) == original) { "磁盘中的文件已更改，未覆盖。请复制当前编辑内容后重新打开。" }; library.install(file, draft); original = draft; saved = true; editing = false } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "未能写入文件" } finally { saving = false }
        }
    }
}

