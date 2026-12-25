package dev.fishpi.mobile.compat.market

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.feature.extensionstore.ExtensionStoreAction as Action
import dev.fishpi.mobile.feature.extensionstore.ExtensionStoreState
import dev.fishpi.mobile.feature.extensionstore.StoreDetail
import dev.fishpi.mobile.feature.extensionstore.isTheme
import dev.fishpi.mobile.feature.extensionstore.themeKey
import dev.fishpi.mobile.parseCustomFishPiTheme
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.market.MarketConfirm
import dev.fishpi.mobile.ui.preferences.PrefSection

@Composable
internal fun MarketDetail(
    detail: StoreDetail,
    state: ExtensionStoreState,
    send: (Action) -> Unit,
    activeTheme: String,
    applyTheme: (String) -> Unit,
    back: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf("详情") }
    val tabs = listOf("详情", "预览", "版本", "评论")
    val selected = detail.selected
    key(selected) {
        var pending by remember { mutableStateOf<Action.ItemAction?>(null) }
        var applying by remember { mutableStateOf(false) }
        val d = detail.item
        val isTheme = d?.isTheme == true
        val owned = d != null && state.owns(d)
        val working = state.acquiringId == selected
        val result = detail.result
        val source = detail.source
        val preview = remember(isTheme, source) {
            if (isTheme && source.isNotBlank()) runCatching { parseCustomFishPiTheme(source) }.getOrNull() else null
        }
        val local = state.installations[selected]
        val saved = isTheme && local?.installed == true
        val installed = local?.matchesSource == true
        val pluginVersion = local?.version
        KitPageColumn {
            KitTopBar("项目详情",back)
            LazyColumn(contentPadding = PaddingValues(horizontal = Kit.sizes.page, vertical = KitSpacing.md), verticalArrangement = Arrangement.spacedBy(KitSpacing.lg)) {
                if (state.authError != null) item { KitEmpty("集市登录失败", state.authError, "重新登录", { send(Action.RetryAuth) }) }
                if (detail.loadError.isNotBlank()) item { KitEmpty("详情加载失败", detail.loadError, "重试", { send(Action.RetryDetail) }) }
                else if (d == null) item { KitEmpty("正在读取详情…") }
                if (d != null) {
                    item { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                                KitBadge(d.kind)
                                Text(d.priceLabel, style = MaterialTheme.typography.labelLarge, color = Kit.colors.muted)
                            }
                            Text(d.marketTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = Kit.colors.text)
                            Text(listOf(d.author,d.version,d.identifier).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                            if (d.description.isNotBlank()) Text(d.description, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text, modifier = Modifier.padding(top = KitSpacing.xs))
                        }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                            if (!owned) KitButton(if (state.purchasingId == d.id) "正在购买…" else "获取 · ${d.priceLabel}", { pending = Action.Purchase(d) }, Modifier.fillMaxWidth(), enabled = state.session != null && d.priceLabel != "标价未知" && state.busyId == null)
                            else {
                                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                                    KitBadge("已拥有", Kit.colors.link)
                                    if (isTheme) {
                                        if (saved) KitBadge("已加入皮肤库", Kit.colors.success)
                                    } else if (pluginVersion != null) {
                                        KitBadge(if (installed) "已安装 v$pluginVersion" else "可更新至 v${d.version}", if (installed) Kit.colors.success else Kit.colors.warm)
                                    }
                                }
                                KitButton(
                                    when {
                                        working -> "正在处理…"
                                        isTheme -> if (saved) "检查并更新藏品" else "下载到皮肤库"
                                        installed -> "已安装此版本"
                                        pluginVersion != null -> "更新至 v${d.version}"
                                        else -> "下载并安装插件"
                                    },
                                    { if (isTheme) send(Action.Install(d)) else pending = Action.Install(d) },
                                    Modifier.fillMaxWidth(),
                                    enabled = state.busyId == null && (isTheme || !installed),
                                )
                                if (saved) KitButton(if (activeTheme == d.themeKey) "正在使用此皮肤" else "应用此皮肤", { applying = true }, Modifier.fillMaxWidth(), enabled = activeTheme != d.themeKey && !working, prominent = false)
                            }
                        }
                        if (result.isNotBlank()) Text(
                            result,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (result.startsWith("操作失败")) Kit.colors.danger else Kit.colors.success,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    } }
                    item { KitTabRow(tabs, tabs.indexOf(tab).coerceAtLeast(0), onSelect = { tab = tabs[it] }) }
                    when (tab) {
                        "详情" -> item {
                            PrefSection("项目信息") {
                                Column(Modifier.fillMaxWidth()) {
                                    InfoRow("购买次数", d.purchaseCount.toString())
                                    if (d.language.isNotBlank()) InfoRow("语言", d.language)
                                    d.upgradeFromId?.let { InfoRow("升级来源", "#$it") }
                                    if (d.status.isNotBlank()) InfoRow("状态", d.status)
                                }
                            }
                        }
                        "版本" -> {
                            if (detail.loadingVersions) item { KitEmpty("正在读取版本…") }
                            if (detail.versionError.isNotBlank()) item { KitEmpty("版本读取失败", detail.versionError, "重试", { send(Action.RetryVersions) }) }
                            item {
                                PrefSection("版本记录") {
                                    Column(Modifier.fillMaxWidth()) {
                                        detail.versions.forEach { v ->
                                            VersionRow(
                                                name = v.version.ifBlank { "#${v.id}" },
                                                price = v.priceLabel,
                                                current = v.id == selected,
                                            ) { send(Action.SelectVersion(v.id)); tab = "详情" }
                                        }
                                    }
                                }
                            }
                        }
                        "预览" -> item {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.lg)) {
                                if (preview != null) {
                                    PrefSection("主题预览") {
                                        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                                                listOf("背景" to preview.palette.background, "表面" to preview.palette.surface, "强调" to preview.palette.accent, "文字" to preview.palette.onSurface).forEach { (label, color) ->
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.small).background(color))
                                                        Text(label, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted, modifier = Modifier.padding(top = 4.dp))
                                                    }
                                                }
                                            }
                                            Text(preview.description, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                                        }
                                    }
                                }
                                if (source.isNotBlank()) PrefSection("源码预览") { SourcePreview(source) }
                                else if (owned) KitButton("读取项目内容", { send(Action.PreviewSource) }, Modifier.fillMaxWidth(), enabled = state.busyId == null)
                                else KitEmpty("尚无公开源码预览","获取后可下载查看。")
                            }
                        }
                        "评论" -> item {
                            PrefSection("项目评论") { MarketComments(detail, state.session != null, send) }
                        }
                    }
                }
            }
        }
        pending?.let { action -> ConfirmStoreAction(action, { pending = null }, { pending = null; send(action) }) }
        if (applying && d != null && saved) MarketConfirm("应用此皮肤？", "将应用已保存的皮肤，保留当前布局。", "确认", { applying = false }, { applying = false; applyTheme(d.themeKey) })
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = KitSpacing.touch).padding(vertical = KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted, modifier = Modifier.width(88.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text, modifier = Modifier.weight(1f))
        }
        KitHairline()
    }
}

@Composable
private fun VersionRow(name: String, price: String, current: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = !current, role = Role.Button, onClick = onClick).padding(vertical = KitSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal)
                Text(price, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            }
            if (current) KitBadge("正在查看", Kit.colors.muted)
            else Text("切换", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, color = Kit.colors.accent)
        }
        KitHairline()
    }
}

@Composable
private fun SourcePreview(raw: String) {
    var page by remember(raw) { mutableIntStateOf(0) }; val span = 2500; val pages = (raw.length + span - 1) / span
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        SelectionContainer { Text(raw.substring(page * span, minOf(raw.length,(page + 1) * span)), style = MaterialTheme.typography.bodySmall, color = Kit.colors.text) }
        if (pages > 1) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            KitIconAction(KitIcons.ChevronLeft, "上一段", { page-- }, enabled = page > 0)
            Text("${page + 1}/$pages", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
            KitIconAction(KitIcons.KeyboardArrowRight, "下一段", { page++ }, enabled = page + 1 < pages)
        }
    }
}

@Composable
private fun MarketComments(detail: StoreDetail, authenticated: Boolean, send: (Action) -> Unit) {
    LaunchedEffect(detail.selected) { send(Action.LoadComments) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        if (detail.loadingComments) KitEmpty("正在读取…") else if (detail.comments.isEmpty() && detail.commentError.isBlank()) KitEmpty("还没有评论")
        if (detail.commentError.isNotBlank()) KitEmpty("评论操作失败", detail.commentError, "刷新", { send(Action.LoadComments) })
        detail.comments.forEach { comment ->
            Column(Modifier.fillMaxWidth().padding(vertical = KitSpacing.sm), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Text(comment.nickname.ifBlank { comment.username }.ifBlank { comment.authorId }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Kit.colors.text, modifier = Modifier.weight(1f))
                    if (comment.createdAt.isNotBlank()) Text(comment.createdAt, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                }
                Text(comment.content, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
            }
            KitHairline()
        }
        KitTextField(value = detail.commentText, onValueChange = { send(Action.EditComment(it)) }, modifier = Modifier.fillMaxWidth(), enabled = !detail.posting, label = "写评论", singleLine = false)
        KitButton(
            if (detail.posting) "正在发布…" else "发布评论",
            onClick = { send(Action.PostComment) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !detail.posting && !detail.loadingComments && authenticated && detail.commentText.isNotBlank(),
            prominent = false,
        )
    }
}
