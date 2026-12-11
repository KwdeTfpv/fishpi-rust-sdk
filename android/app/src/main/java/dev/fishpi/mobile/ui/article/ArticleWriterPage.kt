package dev.fishpi.mobile.ui.article

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import dev.fishpi.mobile.domain.article.ArticleMedia
import dev.fishpi.mobile.domain.article.ArticleWriter
import dev.fishpi.mobile.domain.article.ArticleRecommendedTags
import dev.fishpi.mobile.domain.article.normalizedArticleTags
import dev.fishpi.mobile.ui.back.BackLayer
import dev.fishpi.mobile.ui.content.SafeLinkPreview
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.media.rememberChatAttachmentPicker

@Composable
private fun RawField(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit, modifier: Modifier = Modifier, invalid: Boolean = false, number: Boolean = false, single: Boolean = true) {
    KitFieldRow(label, modifier) {
        KitTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = single,
            isError = invalid,
            keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        )
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    KitSwitchRow(null, label, value, onChange, enabled = enabled)
}

@Composable
private fun MarkdownField(title: String, draft: ArticleMedia, writer: ArticleWriter, focus: FocusRequester, onPreview: (String) -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(draft.text, TextRange(draft.text.length))) }
    val value = if (field.text == draft.text) field else TextFieldValue(draft.text, TextRange(field.selection.end.coerceIn(0, draft.text.length)))
    SideEffect { if (field != value) field = value }
    val picker = rememberChatAttachmentPicker({ uri, video -> if (!writer.locked) draft.add(uri, video, field.selection.end) }, { writer.error = it })
    fun format(prefix: String, suffix: String, sample: String) {
        val range = value.selection; val chosen = value.text.substring(range.min, range.max).ifBlank { sample }
        val replacement = prefix + chosen + suffix
        val next = value.text.replaceRange(range.min, range.max, replacement)
        field = TextFieldValue(next, TextRange(range.min + prefix.length, range.min + prefix.length + chosen.length)); draft.edit(next)
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        KitSectionHeader(title)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            KitIconAction(KitIcons.Image, "插入媒体", picker::openGallery, enabled = !writer.locked)
            KitIconAction(KitIcons.TextBold, "粗体", { format("**", "**", "粗体") }, enabled = !writer.locked)
            KitIconAction(KitIcons.TextItalic, "斜体", { format("*", "*", "斜体") }, enabled = !writer.locked)
            KitIconAction(KitIcons.TextHeading, "标题", { format("\n## ", "\n", "小标题") }, enabled = !writer.locked)
            KitIconAction(KitIcons.ListBullets, "列表", { format("\n- ", "\n", "列表项") }, enabled = !writer.locked)
            KitIconAction(KitIcons.Link, "链接", { format("[", "](https://)", "链接文字") }, enabled = !writer.locked)
            KitIconAction(KitIcons.Eye, "预览", { runCatching { draft.resolved() }.onSuccess(onPreview).onFailure { writer.error = it.message } })
        }
        KitTextField(
            value = value,
            onValueChange = { field = it; draft.edit(it.text) },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            enabled = !writer.locked,
            label = "$title · Markdown",
            minLines = if (title == "正文") 16 else 3,
            maxLines = if (title == "正文") 40 else 16,
            isError = writer.invalid == title,
        )
        ArticleAttachments(draft, !writer.locked)
    }
}

@Composable
internal fun ArticleWriterPage(writer: ArticleWriter, active: Boolean, onClose: () -> Unit) {
    val form = writer.form; val enabled = !writer.locked
    val list = rememberLazyListState(); val titleFocus = remember { FocusRequester() }; val bodyFocus = remember { FocusRequester() }
    val tagsFocus = remember { FocusRequester() }; val rewardFocus = remember { FocusRequester() }; val pointFocus = remember { FocusRequester() }
    val qnaFocus = remember { FocusRequester() }
    var extra by rememberSaveable { mutableStateOf(false) }; var leaving by rememberSaveable { mutableStateOf(false) }
    var preview by remember { mutableStateOf<String?>(null) }; var link by remember { mutableStateOf<String?>(null) }
    fun leave() { if (!writer.busy) { if (writer.dirty && !writer.submittedWithoutId) leaving = true else onClose() } }
    BackLayer("article-writer", active) { leave() }
    LaunchedEffect(writer.invalid) {
        val (index, focus) = when (writer.invalid) { "标题" -> 0 to titleFocus; "正文" -> 1 to bodyFocus; "标签" -> 2 to tagsFocus; "奖励积分" -> 3 to pointFocus; "问答悬赏" -> 3 to qnaFocus; else -> return@LaunchedEffect }
        list.scrollToItem(index); withFrameNanos { }; focus.requestFocus()
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        KitTopBar(if (form.draftId.isBlank()) "写帖子" else "编辑草稿", ::leave)
        if (writer.draftLoading) KitSkeletonList(rows = 2, avatar = false)
        if (writer.draftLoading) { KitSkeletonList(Modifier.padding(Kit.sizes.page), rows = 5, avatar = false); return@Column }
        writer.openFailed?.let { id -> Box(Modifier.fillMaxSize().padding(Kit.sizes.page), contentAlignment = Alignment.Center) { KitEmpty("无法打开草稿", writer.error, "重试") { writer.open(id) } }; return@Column }
        LazyColumn(state = list, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Kit.sizes.section), contentPadding = PaddingValues(Kit.sizes.page)) {
            item { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) { RawField("标题", form.title, enabled, { writer.edit(form.copy(title = it)) }, Modifier.focusRequester(titleFocus), writer.invalid == "标题") } }
            item { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) { MarkdownField("正文", writer.body, writer, bodyFocus) { preview = it } } }
            item { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) { Column {
                RawField("标签 · 最多四个，以逗号分隔", form.tags, enabled, { writer.edit(form.copy(tags = it)) }, Modifier.focusRequester(tagsFocus), writer.invalid == "标签")
                val chosen = normalizedArticleTags(form.tags).split(',').filter(String::isNotBlank)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) { ArticleRecommendedTags.forEach { tag ->
                    KitChip(tag, tag in chosen, { writer.edit(form.copy(tags = (if (tag in chosen) chosen - tag else chosen + tag).joinToString(","))) }, enabled = enabled && (tag in chosen || chosen.size < 4))
                } }
            } } }
            item { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) { Column {
                MarkdownField("打赏内容", writer.reward, writer, rewardFocus) { preview = it }
                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    RawField("打赏积分", form.rewardPoint, enabled, { writer.edit(form.copy(rewardPoint = it)) }, Modifier.weight(1f).focusRequester(pointFocus), invalid = writer.invalid == "奖励积分", number = true)
                    IntField("问答悬赏", form.qnaOfferPoint.toInt(), enabled, Modifier.weight(1f).focusRequester(qnaFocus)) { writer.edit(form.copy(qnaOfferPoint = it.toLong())) }
                }
            } } }
            item { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                Text("发布设置", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                Toggle("允许评论", form.commentable, enabled) { writer.edit(form.copy(commentable = it)) }
                Toggle("匿名发布", form.anonymous, enabled) { writer.edit(form.copy(anonymous = it)) }
                Toggle("通知关注者", form.notifyFollowers, enabled) { writer.edit(form.copy(notifyFollowers = it)) }
                if (form.showInList in 0..1) Toggle("在列表中显示", form.showInList == 1, enabled) { writer.edit(form.copy(showInList = if (it) 1 else 0)) }
                else IntField("列表展示值", form.showInList, enabled) { writer.edit(form.copy(showInList = it)) }
                KitHairline(Modifier.fillMaxWidth())
                KitTextAction(if (extra) "收起草稿专有字段" else "草稿专有字段", { extra = !extra }, compact = true)
                if (extra) {
                    Text("以下值随草稿保存，不通过正式发布接口提交。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                    RawField("想法内容", form.thoughtContent, enabled, { writer.edit(form.copy(thoughtContent = it)) }, single = false)
                    IntField("文章类型", form.articleType, enabled) { writer.edit(form.copy(articleType = it)) }
                    RawField("专栏编号", form.columnId, enabled, { writer.edit(form.copy(columnId = it)) })
                    RawField("专栏标题", form.columnTitle, enabled, { writer.edit(form.copy(columnTitle = it)) })
                    RawField("章节编号", form.chapterNo, enabled, { writer.edit(form.copy(chapterNo = it)) })
                    if (form.statement in 0..1) Toggle("原创声明", form.statement == 1, enabled) { writer.edit(form.copy(statement = if (it) 1 else 0)) }
                    else IntField("原创声明值", form.statement, enabled) { writer.edit(form.copy(statement = it)) }
                }
            } }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.xs)) {
            KitHairline(Modifier.fillMaxWidth())
            writer.error?.let { Text(it, color = Kit.colors.danger, style = MaterialTheme.typography.bodyMedium) }
            if (writer.submittedWithoutId) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { KitTextAction(if (writer.needsDraftCheck) "去草稿箱核对" else "返回列表核对", onClose, compact = true) } else Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitButton("保存草稿", writer::save, Modifier.weight(1f), enabled, false); KitButton("发布帖子", writer::requestPublish, Modifier.weight(1f), enabled)
            }
        }
    }
    preview?.let { source ->
        KitDialog(onDismissRequest = { preview = null }, title = "内容预览", dismissLabel = "返回编辑") {
            Column(Modifier.verticalScroll(rememberScrollState())) {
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
    }) { Text("普通发布直接提交；优质发布会申请优质内容奖励。请在提交前确认内容，发布后的 24 小时内不能删除。") }
}

@Composable
private fun IntField(label: String, number: Int, enabled: Boolean, modifier: Modifier = Modifier, onChange: (Int) -> Unit) {
    var raw by remember { mutableStateOf(number.toString()) }
    val text = if (raw.toIntOrNull() == number || number == 0 && (raw == "" || raw == "-")) raw else number.toString()
    RawField(label, text, enabled, { next ->
        if (next.isEmpty() || next == "-") { raw = next; onChange(0) }
        else next.toIntOrNull()?.let { raw = next; onChange(it) }
    }, modifier, number = true)
}

