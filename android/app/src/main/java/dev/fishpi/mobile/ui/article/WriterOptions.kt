package dev.fishpi.mobile.ui.article

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import dev.fishpi.mobile.domain.article.*
import dev.fishpi.mobile.ui.kit.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.writerTarget(writer: ArticleWriter, name: String, input: Boolean = false): Modifier {
    val anchor = remember { BringIntoViewRequester() }
    val focus = remember { FocusRequester() }
    if (writer.invalid == name) {
        LaunchedEffect(writer.validationAttempt) {
            withFrameNanos { }
            if (input) focus.requestFocus()
            anchor.bringIntoView()
        }
    }
    return bringIntoViewRequester(anchor).then(if (input) Modifier.focusRequester(focus) else Modifier)
}

@Composable
internal fun WriterTags(writer: ArticleWriter) {
    val form = writer.form
    val chosen = remember(form.tags) { articleTags(form.tags) }
    Column {
        KitTextField(form.tags, { writer.edit(form.copy(tags = it)) }, Modifier.writerTarget(writer, "标签", true),
            label = "标签 · ${chosen.size}/4", placeholder = "添加标签，用逗号分隔", enabled = !writer.locked,
            isError = writer.invalid == "标签" || chosen.size > 4,
            supportingText = if (chosen.size > 4) "建议保留最相关的四个标签" else null)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            ArticleRecommendedTags.forEach { tag ->
                KitChip(tag, tag in chosen, {
                    val next = if (tag in chosen) chosen - tag else chosen + tag
                    writer.edit(form.copy(tags = next.joinToString(",")))
                }, enabled = !writer.locked && (tag in chosen || chosen.size < 4))
            }
        }
    }
}

@Composable
private fun WriterSection(title: String, detail: String, writer: ArticleWriter, issues: Set<String>, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LaunchedEffect(writer.validationAttempt) { if (writer.invalid in issues) expanded = true }
    Column(Modifier.fillMaxWidth()) {
        KitHairline()
        Row(Modifier.fillMaxWidth().heightIn(min = KitSpacing.top)
            .semantics { stateDescription = if (expanded) "已展开" else "已折叠" }
            .clickable(role = Role.Button, onClickLabel = if (expanded) "收起" else "展开") {
                focus.clearFocus()
                expanded = !expanded
            }.padding(vertical = KitSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Kit.colors.text)
                if (!expanded) Text(detail, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            }
            Icon(if (expanded) KitIcons.KeyboardArrowDown else KitIcons.KeyboardArrowRight, null, tint = Kit.colors.muted)
        }
        if (expanded) Column(Modifier.fillMaxWidth().padding(bottom = KitSpacing.lg), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm), content = content)
    }
}

@Composable
private fun OptionField(writer: ArticleWriter, name: String, label: String, value: String, modifier: Modifier = Modifier,
                        number: Boolean = false, multiline: Boolean = false, change: (String) -> Unit) {
    KitTextField(value, change, modifier.writerTarget(writer, name, true), label = label, enabled = !writer.locked,
        singleLine = !multiline, minLines = if (multiline) 3 else 1, maxLines = if (multiline) 16 else 1,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        isError = writer.invalid == name)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(writer: ArticleWriter, name: String, label: String, choices: Map<Int, String>, current: Int, change: (Int) -> Unit) {
    Column(Modifier.writerTarget(writer, name)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (writer.invalid == name) Kit.colors.danger else Kit.colors.muted)
        FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            choices.forEach { (key, text) -> KitChip(text, key == current, { change(key) }, enabled = !writer.locked) }
        }
    }
}

private val WriterTypes = ArticleTypes + mapOf(3 to "思绪（仅草稿）", 4 to "其他（仅草稿）")

@Composable
internal fun WriterOptions(writer: ArticleWriter, reward: WriterEditor, docked: Boolean, gallery: () -> Unit, preview: (WriterEditor) -> Unit) {
    val form = writer.form
    val enabled = !writer.locked
    val price = form.rewardPoint.ifBlank { "0" }
    val typeLabel = WriterTypes[form.articleType] ?: "请选择文章类型"
    WriterSection("打赏与悬赏", "打赏 $price 积分 · 问答悬赏 ${form.qnaOfferPoint} 积分", writer,
        setOf("奖励积分", "问答悬赏", "打赏内容", "打赏附件")) {
        var offer by rememberSaveable { mutableStateOf(form.qnaOfferPoint.toString()) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
            OptionField(writer, "奖励积分", "打赏积分", form.rewardPoint, Modifier.weight(1f), number = true) {
                writer.edit(form.copy(rewardPoint = it))
            }
            OptionField(writer, "问答悬赏", "问答悬赏", offer, Modifier.weight(1f), number = true) { text ->
                val amount = if (text.isEmpty()) 0L else text.toLongOrNull()
                if (amount != null) {
                    offer = text
                    writer.edit(form.copy(qnaOfferPoint = amount))
                }
            }
        }
        Text("打赏设为 0 时请留空打赏内容。仅问答帖可设置悬赏，至少 20 积分。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("打赏内容", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Kit.colors.text)
            WriterCount(reward)
        }
        if (!docked) MarkdownTools(reward, gallery, preview)
        MarkdownField(reward, false, Modifier.writerTarget(writer, "打赏内容", true))
        WriterAttachments(reward)
    }
    WriterSection("发布设置", listOf(typeLabel, ArticleStatements[form.statement]?.takeIf { form.statement != 0 },
        if (form.anonymous) "匿名" else "署名", if (!form.commentable) "关闭评论" else null,
        if (form.notifyFollowers) "通知关注者" else null, if (form.showInList == 0) "列表隐藏" else null).filterNotNull().joinToString(" · "),
        writer, setOf("类型", "声明", "列表展示")) {
        Choices(writer, "类型", "文章类型", WriterTypes, form.articleType) { writer.edit(form.copy(articleType = it)) }
        if (form.articleType == 5) Text("请在「打赏与悬赏」设置至少 20 积分的问答悬赏。", color = Kit.colors.muted, style = MaterialTheme.typography.bodySmall)
        Choices(writer, "声明", "声明", ArticleStatements, form.statement) { writer.edit(form.copy(statement = it)) }
        KitSwitchRow(null, "允许评论", form.commentable, { writer.edit(form.copy(commentable = it)) }, enabled = enabled)
        KitSwitchRow(null, "匿名发布", form.anonymous, { writer.edit(form.copy(anonymous = it)) }, enabled = enabled)
        KitSwitchRow(null, "通知关注者", form.notifyFollowers, { writer.edit(form.copy(notifyFollowers = it)) }, enabled = enabled)
        KitSwitchRow(null, "在列表中显示", form.showInList == 1, { writer.edit(form.copy(showInList = if (it) 1 else 0)) },
            Modifier.writerTarget(writer, "列表展示"), enabled = enabled, showDivider = false)
    }
    val column = form.columnTitle.ifBlank { form.columnId }.ifBlank { "长篇专栏与章节" }
    WriterSection("更多选项", "$column · " + if (form.thoughtContent.isEmpty()) "想法草稿" else "已填写想法",
        writer, setOf("专栏", "专栏编号", "专栏标题", "专栏封面", "章节", "想法内容")) {
        Text("仅长篇可关联专栏。填写已有编号或新建标题，二选一。", Modifier.writerTarget(writer, "专栏"),
            color = Kit.colors.muted, style = MaterialTheme.typography.bodySmall)
        OptionField(writer, "专栏编号", "已有专栏编号", form.columnId, number = true) { writer.edit(form.copy(columnId = it)) }
        OptionField(writer, "专栏标题", "新专栏标题", form.columnTitle) { writer.edit(form.copy(columnTitle = it)) }
        OptionField(writer, "章节", "章节编号", form.chapterNo, number = true) { writer.edit(form.copy(chapterNo = it)) }
        OptionField(writer, "专栏封面", "专栏封面地址 · 仅发布时使用", form.columnCover) { writer.edit(form.copy(columnCover = it)) }
        OptionField(writer, "想法内容", "想法内容 · 仅保存到草稿，发布前须清空", form.thoughtContent, multiline = true) {
            writer.edit(form.copy(thoughtContent = it))
        }
    }
}
