package dev.fishpi.mobile.ui.article

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import dev.fishpi.mobile.domain.article.ArticleWriter
import dev.fishpi.mobile.ui.back.BackLayer
import dev.fishpi.mobile.ui.content.SafeLinkPreview
import dev.fishpi.mobile.ui.kit.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArticleWriterPage(writer: ArticleWriter, active: Boolean, onClose: () -> Unit) {
    val form = writer.form
    val enabled = !writer.locked
    val focusManager = LocalFocusManager.current
    val scroll = rememberScrollState()
    val options = rememberSaveableStateHolder()
    val body = remember(writer, writer.instance) { WriterEditor(writer, writer.body) }
    val reward = remember(writer, writer.instance) { WriterEditor(writer, writer.reward) }
    val bodyGallery = rememberWriterGallery(body)
    val rewardGallery = rememberWriterGallery(reward)
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var preview by remember { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf<String?>(null) }
    var replay by remember { mutableStateOf(false) }
    var stopTracking by remember { mutableStateOf(false) }
    val ime = WindowInsets.isImeVisible
    val dock = when {
        fullscreen -> body
        !ime || !enabled -> null
        body.focused -> body
        reward.focused -> reward
        else -> null
    }
    fun showPreview(editor: WriterEditor) {
        try {
            preview = editor.media.resolved()
            writer.clearIssue()
        } catch (e: Exception) {
            writer.error = e.message ?: "请先检查附件状态"
        }
    }
    fun leave() {
        if (fullscreen) {
            fullscreen = false
        } else if (!writer.busy) {
            if (writer.dirty && !writer.submittedWithoutId) leaving = true else onClose()
        }
    }
    BackLayer("article-writer", active) { leave() }
    LaunchedEffect(fullscreen) {
        if (fullscreen && enabled) body.focus.requestFocus()
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        if (fullscreen) {
            KitTopBar("专注写作", ::leave) {
                WriterCount(body)
                KitIconAction(KitIcons.Eye, "预览正文", { showPreview(body) })
                KitTextAction("完成", ::leave, compact = true)
            }
        } else {
            KitTopBar(if (form.draftId.isBlank()) "写帖子" else "编辑草稿", ::leave) {
                if (!writer.submittedWithoutId) {
                    KitIconAction(KitIcons.FloppyDisk, "保存草稿", {
                        focusManager.clearFocus()
                        writer.save()
                    }, enabled = enabled)
                    KitButton("发布", {
                        focusManager.clearFocus()
                        writer.requestPublish()
                    }, enabled = enabled)
                }
            }
        }
        if (writer.draftLoading) {
            KitSkeletonList(Modifier.padding(Kit.sizes.page), rows = 5, avatar = false)
            return@Column
        }
        writer.openFailed?.let { id ->
            Box(Modifier.fillMaxSize().padding(Kit.sizes.page), contentAlignment = Alignment.Center) {
                KitEmpty("无法打开草稿", writer.error, "重试") { writer.open(id) }
            }
            return@Column
        }
        if (writer.busy) KitProgressBar(null)
        Column(Modifier.weight(1f).fillMaxWidth()
            .then(if (fullscreen) Modifier else Modifier.verticalScroll(scroll))
            .padding(horizontal = Kit.sizes.page, vertical = if (fullscreen) KitSpacing.xs else KitSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            if (!fullscreen) {
                KitTextField(form.title, { writer.edit(form.copy(title = it)) },
                    Modifier.writerTarget(writer, "标题", true).semantics { contentDescription = "标题" },
                    placeholder = "请输入标题", enabled = enabled, singleLine = true, isError = writer.invalid == "标题",
                    textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
                if (dock !== body) MarkdownTools(body, bodyGallery, ::showPreview)
            }
            MarkdownField(body, fullscreen, if (fullscreen) Modifier.weight(1f) else Modifier.writerTarget(writer, "正文", true))
            WriterAttachments(body)
            if (!fullscreen) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                    Text("Markdown", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                    WriterCount(body)
                    KitTextAction("全屏", { fullscreen = true }, enabled = enabled, compact = true)
                }
                WriterTags(writer)
                options.SaveableStateProvider("writer-options") {
                    Column { WriterOptions(writer, reward, dock === reward, rewardGallery, ::showPreview) }
                }
            }
        }
        writer.error?.let { error ->
            Text(error, Modifier.fillMaxWidth().heightIn(max = KitSpacing.touch * 2).verticalScroll(rememberScrollState())
                .padding(horizontal = Kit.sizes.page, vertical = KitSpacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
                color = Kit.colors.danger, style = MaterialTheme.typography.bodyMedium)
        }
        if (writer.submittedWithoutId) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Kit.sizes.page),
                horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitTextAction(if (writer.needsDraftCheck) "去草稿箱核对" else "返回列表核对", onClose, enabled = !writer.busy, compact = true)
                KitTextAction("结束核对", { stopTracking = true }, enabled = !writer.busy, compact = true)
                KitTextAction(if (writer.busy) "正在核对…" else "原请求重试", { replay = true }, enabled = !writer.busy, compact = true)
            }
        } else if (dock != null) {
            KitHairline()
            Row(Modifier.fillMaxWidth().padding(horizontal = KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    MarkdownTools(dock, if (dock.body) bodyGallery else rewardGallery, ::showPreview, fullscreen)
                }
                if (!fullscreen) {
                    WriterCount(dock)
                    if (dock.body) KitTextAction("全屏", { fullscreen = true }, compact = true)
                }
            }
        }
    }
    preview?.let { source ->
        KitDialog(onDismissRequest = { preview = null }, title = "内容预览", dismissLabel = "返回编辑") {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (source.isBlank()) Text("尚未填写内容") else ArticleProse(source, emptyList(), emptyList(), { link = "https://fishpi.cn/member/${android.net.Uri.encode(it)}" }, { link = it })
            }
        }
    }
    link?.let { SafeLinkPreview(it) { link = null } }
    if (leaving) KitDialog(onDismissRequest = { leaving = false }, title = "放弃未保存的修改？", actions = {
        KitTextAction("继续编辑", { leaving = false }, compact = true)
        KitTextAction("放弃修改", { leaving = false; onClose() }, compact = true)
    }) { Text("可以继续编辑并保存到草稿箱。") }
    if (writer.confirming) KitDialog(onDismissRequest = writer::cancelPublish, title = "选择发布方式", actions = {
        KitTextAction("取消", writer::cancelPublish, compact = true)
        KitTextAction("普通发布", { writer.publish(false) }, compact = true)
        KitTextAction("优质发布", { writer.publish(true) }, compact = true)
    }) { WriterSummary(writer.summary, "普通发布直接提交；优质发布会申请优质内容奖励。发布后的 24 小时内不能删除。") }
    if (stopTracking) KitDialog(onDismissRequest = { stopTracking = false }, title = "已人工核对结果？", confirmLabel = "结束核对", onConfirm = { stopTracking = false; writer.stopTracking() }) {
        WriterSummary(writer.summary, "将删除本机记录及当前编辑内容，不撤销或确认服务器操作。再次提交可能重复创建。")
    }
    if (replay) KitDialog(onDismissRequest = { replay = false }, title = "确认按原请求重试？", confirmLabel = "确认重试", onConfirm = { replay = false; writer.replay() }) {
        WriterSummary(writer.summary, "将使用原提交键取回回执。如果上次未送达，会实际执行这次操作。")
    }
}

@Composable
private fun ColumnScope.WriterSummary(summary: String, warning: String) {
    Text("$summary\n\n$warning", Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))
}
