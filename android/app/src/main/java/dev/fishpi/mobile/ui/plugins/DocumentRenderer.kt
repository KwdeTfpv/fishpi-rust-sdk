package dev.fishpi.mobile.ui.plugins

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import dev.fishpi.mobile.compat.content.safeWebSource
import dev.fishpi.mobile.feature.pluginui.*
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.content.RichContent
import dev.fishpi.mobile.ui.content.SafeLinkPreview
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.overlay.LocalMediaOverlay

internal class DocumentRenderer(private val frame: Long, private val form: PluginFormState, private val controller: PluginUiController, private val user: (String) -> Unit, private val article: (String) -> Unit) {
    private fun action(id: String, node: String) = controller.dispatchFrame(frame, PluginUiAction.TriggerAction(id, node))
    private fun Modifier.act(id: String, node: String) = if (id.isBlank()) this else clickable(role = Role.Button) { action(id, node) }
    @Composable private fun Children(nodes: List<PluginUiNode>) { nodes.forEach { key(it.id) { Node(it) } } }
    @Composable private fun Label(text: String) { if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.titleMedium) }
    @Composable private fun Detail(text: String) { if (text.isNotBlank()) Text(text, color = Kit.colors.muted, style = MaterialTheme.typography.bodySmall) }
    @Composable private fun Styled(text: String, style: String) { Text(text, style = when(style) { "title" -> MaterialTheme.typography.titleLarge; "caption", "muted" -> MaterialTheme.typography.bodySmall; else -> MaterialTheme.typography.bodyMedium }) }
    @Composable private fun Markdown(source: String) {
        var link by remember { mutableStateOf<String?>(null) }
        RichContent(source, user, markdown = true, onOpenLink = { raw ->
            val uri = Uri.parse(raw); val path = uri.pathSegments
            if (uri.host.equals("fishpi.cn", true) && path.size == 2 && path.first() == "article" && path.last().isNotBlank()) article(path.last()) else link = raw
        })
        link?.let { SafeLinkPreview(it) { link = null } }
    }
    @Composable private fun Picture(url: String, caption: String, modifier: Modifier) {
        val source = safeWebSource(url)
        if (source == null) { Detail("图片地址不可用"); return }
        val media = LocalMediaOverlay.current
        SubcomposeAsyncImage(model = source, imageLoader = rememberFishPiImageLoader(), contentDescription = caption.ifBlank { "插件图片" }, contentScale = ContentScale.Fit,
            modifier = modifier.clip(RoundedCornerShape(KitSpacing.md)).clickable { media.open(listOf(source), 0) }, loading = { Box(contentAlignment = Alignment.Center) { KitInlineLoading("正在加载图片") } }, error = { Text("图片加载失败") })
    }
    @Composable private fun ScrollRow(content: @Composable RowScope.() -> Unit) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm), verticalAlignment = Alignment.CenterVertically, content = content)
    }
    @Composable private fun StatCard(n: PluginUiNode.Stat) {
        val icon = pluginUiIcon(n.icon)
        Column(
            Modifier.fillMaxWidth().padding(vertical = KitSpacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = n.label, tint = Kit.colors.accent, modifier = Modifier.size(20.dp))
            Text(n.label, color = Kit.colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            Text(n.value, color = Kit.colors.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Detail(n.detail)
        }
    }
    @Composable private fun ActionBarNode(actions: List<PluginUiButton>) {
        val tiles = actions.any { it.icon.isNotBlank() || it.detail.isNotBlank() }
        if (!tiles) {
            ScrollRow { actions.forEach { a -> KitButton(a.label, { action(a.actionId, a.id) }, enabled = a.enabled && a.actionId.isNotBlank()) } }
            return
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            actions.forEach { a ->
                val icon = pluginUiIcon(a.icon)
                val enabled = a.enabled && a.actionId.isNotBlank()
                Column(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(KitRadius.card))
                        .clickable(enabled = enabled, role = Role.Button) { action(a.actionId, a.id) }
                        .padding(vertical = KitSpacing.sm, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (icon != null) Icon(icon, contentDescription = a.label, tint = if (enabled) Kit.colors.accent else Kit.colors.muted, modifier = Modifier.size(24.dp))
                    Text(a.label, color = if (enabled) Kit.colors.text else Kit.colors.muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    if (a.detail.isNotBlank()) Text(a.detail, color = Kit.colors.muted, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                }
            }
        }
    }
    @Composable fun Node(n: PluginUiNode) { when(n) {
        is PluginUiNode.Text -> Styled(n.text, n.style)
        is PluginUiNode.Markdown -> Markdown(n.text)
        is PluginUiNode.Stream -> {
            val cell = controller.streamCell(n.streamId)
            val text = cell.text; val done = cell.done
            val shown = remember(text, done, n.markdown) { if (n.markdown) StreamingMarkdownProjection.project(text, done) else text }
            Column { if (shown.isNotBlank()) { if (n.markdown) Markdown(shown) else Styled(shown,n.style) }
                if (!done) { KitSkeletonList(rows = 1, avatar = false); Detail("正在生成…") } else if (shown.isBlank()) Detail("没有输出") }
        }
        is PluginUiNode.Image -> Column { Picture(n.url,n.caption,Modifier.fillMaxWidth().aspectRatio(1.65f)); Detail(n.caption) }
        is PluginUiNode.Divider -> KitHairline()
        is PluginUiNode.Space -> Spacer(Modifier.height(n.height.coerceIn(0,512).dp))
        is PluginUiNode.Json -> KitPanel { SelectionContainer { Text(n.json, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } }
        is PluginUiNode.Loading -> Detail(n.text)
        is PluginUiNode.Empty -> KitEmpty(n.text)
        is PluginUiNode.Error -> Text(n.text, color = Kit.colors.danger)
        is PluginUiNode.Card -> KitPanel(Modifier.fillMaxWidth().act(n.actionId, n.id)) { Label(n.title); Detail(n.subtitle); Children(n.children) }
        is PluginUiNode.Section -> Column(verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) { Label(n.title); Children(n.children) }
        is PluginUiNode.Row -> Columns(n.children)
        is PluginUiNode.Columns -> Columns(n.children)
        is PluginUiNode.Tabs -> {
            var picked by rememberSaveable(n.id) { mutableStateOf(n.tabs.firstOrNull()?.id) }
            val selected = n.tabs.firstOrNull { it.id == picked } ?: n.tabs.firstOrNull()
            if (selected == null) KitEmpty("暂无标签页") else Column(verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
                Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup()) { n.tabs.forEach { t -> Tab(t == selected, onClick = { picked = t.id }, text = { Text(t.label) }) } }
                key(selected.id) { Children(selected.children) }
            }
        }
        is PluginUiNode.Input -> {
            val value = (form.values[n.name] as? PluginFormValue.Text)?.value ?: n.value
            var reveal by remember { mutableStateOf(false) }
            KitTextField(value,{ controller.dispatchFrame(frame, PluginUiAction.ChangeText(n.name,it)) }, Modifier.fillMaxWidth(), label = n.label, placeholder = n.placeholder, singleLine = !n.multiline || n.secure,
                minLines = if (n.multiline && !n.secure) 3 else 1, visualTransformation = if (n.secure && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (n.secure) KeyboardType.Password else KeyboardType.Text))
            if (n.secure) KitTextAction(if (reveal) "隐藏密码" else "显示密码", { reveal = !reveal }, compact = true)
        }
        is PluginUiNode.Number -> {
            val current = (form.values[n.name] as? PluginFormValue.Number)?.value ?: n.value
            var draft by rememberSaveable(n.name) { mutableStateOf(current.toString().removeSuffix(".0")) }
            fun valid(v: Double?) = v != null && v.isFinite() && (n.min == null || v >= n.min) && (n.max == null || v <= n.max)
            KitTextField(draft,{ s -> draft = s; s.toDoubleOrNull()?.takeIf { valid(it) }?.let { controller.dispatchFrame(frame, PluginUiAction.ChangeNumber(n.name,it)) } }, Modifier.fillMaxWidth(), label = n.label, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = !valid(draft.toDoubleOrNull()), supportingText = if (!valid(draft.toDoubleOrNull())) "请输入有效数字（${n.min ?: "不限"} ～ ${n.max ?: "不限"}），当前有效值 $current" else null)
        }
        is PluginUiNode.Switch -> {
            val checked = (form.values[n.name] as? PluginFormValue.Bool)?.value ?: n.checked
            KitSwitchRow(icon = null, title = n.label, checked = checked, onChange = { controller.dispatchFrame(frame, PluginUiAction.ChangeBool(n.name, it)) }, showDivider = false)
        }
        is PluginUiNode.Select -> Column { Label(n.label); ScrollRow { n.options.forEach { o ->
            KitChip(o.label, ((form.values[n.name] as? PluginFormValue.Text)?.value ?: n.value) == o.value, onClick = { controller.dispatchFrame(frame, PluginUiAction.ChangeText(n.name,o.value)); if (n.actionId.isNotBlank()) controller.dispatchFrame(frame, PluginUiAction.TriggerAction(n.actionId,n.id,mapOf(n.name to PluginFormValue.Text(o.value)))) })
        } }; if (n.options.isEmpty()) Detail("暂无选项") }
        is PluginUiNode.Chips -> { val values = (form.values[n.name] as? PluginFormValue.Strings)?.value ?: n.values
            if (n.options.isEmpty()) Detail("暂无选项") else ScrollRow { n.options.forEach { o -> KitChip(o.label, o.value in values, { controller.dispatchFrame(frame, PluginUiAction.ChangeStrings(n.name, if (o.value in values) values - o.value else values + o.value)) }) } } }
        is PluginUiNode.Slider -> {
            val range = n.min.isFinite() && n.max.isFinite() && n.min < n.max
            if (!range) Detail("${n.label}：无可调范围") else { val raw = (form.values[n.name] as? PluginFormValue.Number)?.value?.toFloat() ?: n.value
                val v = if (raw.isFinite()) raw.coerceIn(n.min,n.max) else n.min
                Column { Text("${n.label}：${v.toString().removeSuffix(".0")}"); KitSlider(v.toDouble(), { controller.dispatchFrame(frame, PluginUiAction.ChangeNumber(n.name, it)) }, valueRange = n.min.toDouble()..n.max.toDouble()) } }
        }
        is PluginUiNode.ListNode -> Column { if (n.items.isEmpty()) KitEmpty("列表为空"); n.items.forEach { item -> Column(Modifier.fillMaxWidth().act(item.actionId,item.id).padding(vertical = KitSpacing.sm)) { Label(item.title); Detail(item.subtitle) }; KitHairline() } }
        is PluginUiNode.Table -> { if (n.rows.isEmpty() && n.headers.isEmpty()) KitEmpty("表格为空") else Column(Modifier.horizontalScroll(rememberScrollState())) {
            val count = maxOf(n.headers.size, n.rows.maxOfOrNull { it.size } ?: 0)
            (listOfNotNull(n.headers.takeIf { it.isNotEmpty() }) + n.rows).forEachIndexed { i, row -> Row { repeat(count) { c -> Text(row.getOrNull(c).orEmpty(),Modifier.width(KitSpacing.touch * 3).padding(KitSpacing.sm),style = if (i == 0 && n.headers.isNotEmpty()) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium) } }; KitHairline() }
        } }
        is PluginUiNode.Stat -> StatCard(n)
        is PluginUiNode.UserCard -> KitPanel(Modifier.fillMaxWidth().act(n.actionId,n.id)) { Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            if (n.avatar.isNotBlank()) Picture(n.avatar,n.displayName,Modifier.size(KitSpacing.touch)); Column { Label(n.displayName.ifBlank { n.username }); Detail(n.username) } }; if (n.username.isNotBlank()) KitTextAction("查看用户", { user(n.username) }, compact = true) }
        is PluginUiNode.ArticleCard -> KitPanel(Modifier.fillMaxWidth().act(n.actionId,n.id)) { Label(n.title); Detail(n.preview); if (n.articleId.isNotBlank()) KitTextAction("查看帖子", { article(n.articleId) }, compact = true) }
        is PluginUiNode.ActionBar -> ActionBarNode(n.actions)
        is PluginUiNode.Button -> KitButton(n.label,{ action(n.actionId,n.id) },enabled = n.enabled && n.actionId.isNotBlank())
    } }
    @Composable private fun Columns(nodes: List<PluginUiNode>) {
        val statRow = nodes.all { it is PluginUiNode.Stat }
        val perRow = when {
            !statRow -> 3
            nodes.size <= 4 -> nodes.size
            nodes.size % 4 == 0 -> 4
            nodes.size <= 6 -> 3
            else -> 4
        }
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            nodes.chunked(perRow.coerceAtLeast(1)).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    group.forEach { key(it.id) { Box(Modifier.weight(1f)) { Node(it) } } }
                }
            }
        }
    }
}

internal fun pluginUiIcon(name: String): ImageVector? = when (name) {
    "food" -> KitIcons.CardGiftcard
    "water" -> KitIcons.Air
    "mood" -> KitIcons.SentimentSatisfied
    "energy" -> KitIcons.Favorite
    "xp" -> KitIcons.StarOutline
    "friend" -> KitIcons.HandHeart
    "coin" -> KitIcons.Payments
    "item" -> KitIcons.Storefront
    "clock" -> KitIcons.Clock
    "pet" -> KitIcons.Person
    "car" -> KitIcons.WorkOutline
    "partner" -> KitIcons.Group
    "cultivation" -> KitIcons.Palette
    "heart" -> KitIcons.Favorite
    "warning" -> KitIcons.WarningAmber
    "play" -> KitIcons.EmojiEmotions
    "rest" -> KitIcons.Clock
    "wake" -> KitIcons.Clock
    "refresh" -> KitIcons.Refresh
    "close" -> KitIcons.Close
    else -> null
}
