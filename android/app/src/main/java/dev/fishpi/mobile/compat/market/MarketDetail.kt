package dev.fishpi.mobile.compat.market

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import dev.fishpi.mobile.*
import dev.fishpi.mobile.compat.routes.LegacyRouteBindings
import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.feature.extensionstore.ExtensionStoreState
import dev.fishpi.mobile.plugin.*
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.market.MarketConfirm
import kotlinx.coroutines.*

@Composable
internal fun MarketDetail(bindings: LegacyRouteBindings, seed: ExtensionStoreItem, state: ExtensionStoreState, buy: (ExtensionStoreItem) -> Unit, back: () -> Unit) {
    val api = ExtensionStoreClient.shared; val token = state.session?.accessToken
    var selected by rememberSaveable { mutableLongStateOf(seed.id) }; var tab by rememberSaveable { mutableStateOf("详情") }
    var versions by remember { mutableStateOf(emptyList<ExtensionStoreItem>()) }; var versionError by remember { mutableStateOf("") }; var versionRetry by remember { mutableIntStateOf(0) }
    LaunchedEffect(token,versionRetry) {
        versionError = ""
        try { versions = withContext(Dispatchers.IO) { api.getItemVersions(seed.id,token) } }
        catch (e: CancellationException) { throw e } catch (e: Exception) { versionError = e.message ?: "版本获取失败" }
    }
    key(selected,token) {
        var item by remember { mutableStateOf<ExtensionStoreItem?>(null) }; var loadError by remember { mutableStateOf("") }; var retry by remember { mutableIntStateOf(0) }
        var working by remember { mutableStateOf(false) }; var result by remember { mutableStateOf("") }; var raw by remember { mutableStateOf("") }; var installed by remember { mutableStateOf(false) }
        var confirm by remember { mutableStateOf("") }; val scope = rememberCoroutineScope()
        LaunchedEffect(retry) {
            loadError = ""
            try { item = withContext(Dispatchers.IO) { api.getItem(selected,token) } }
            catch (e: CancellationException) { throw e } catch (e: Exception) { loadError = e.message ?: "加载详情失败" }
        }
        val d = item; val isTheme = d?.type == ExtensionStoreClient.TypeAppTheme
        val owned = d != null && (d.isPurchased || state.purchasedItems.any { it.id == d.id })
        val key = d?.let { "custom:${storeThemeKey(it.identifier,it.id)}" }
        val source = raw.ifBlank { d?.code.orEmpty() }; val preview = remember(isTheme,source) { if (isTheme && source.isNotBlank()) runCatching { parseCustomFishPiTheme(source) }.getOrNull() else null }
        val saved = d != null && isTheme && bindings.storeThemeInstalled(d.identifier,d.id)
        val pluginName = d?.identifier.orEmpty().ifBlank { d?.name.orEmpty() }.ifBlank { "store-plugin-$selected" }
        LaunchedEffect(d,source) { if (d != null && !isTheme) installed = withContext(Dispatchers.IO) { val manager = PluginManager.get(); source.isNotBlank() && manager.storePluginMatchesSource(bindings.session.handle, pluginName, source) } }
        val pluginInfo = remember(d?.id, installed) { if (d == null || isTheme) null else runCatching { PluginManager.get().storePluginInfo(bindings.session.handle, pluginName) }.getOrNull() }
        fun acquire(save: Boolean) {
            if (d == null || working || !owned) return
            working = true; result = ""
            scope.launch {
                try {
                    val code = withContext(Dispatchers.IO) { api.downloadItemContent(d).also { require(it.isNotBlank()) { "下载内容为空" } } }; raw = code
                    if (!save) tab = "预览" else if (isTheme) { bindings.onSaveStoreTheme(d.identifier,d.id,code).getOrThrow(); result = "已加入皮肤库，尚未应用" }
                    else { PluginManager.get().installStore(bindings.session.handle, pluginName, code); installed = true; result = "已安装，插件保持停用" }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { result = "操作失败：${e.message ?: "请求失败"}" } finally { working = false }
            }
        }
        KitPageColumn {
            KitTopBar("项目详情",back)
            LazyColumn(contentPadding = PaddingValues(horizontal = Kit.sizes.page, vertical = Kit.sizes.item), verticalArrangement = Arrangement.spacedBy(Kit.sizes.section)) {
                if (loadError.isNotBlank()) item { KitEmpty("详情加载失败",loadError,"重试",{ retry++ }) }
                else if (d == null) item { KitEmpty("正在读取详情…") }
                if (d != null) {
                    item { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                        Text("${d.kind} · ${d.priceLabel}", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                        Text(d.marketTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(listOf(d.author,d.version,d.identifier).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                        if (d.description.isNotBlank()) Text(d.description, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = KitSpacing.xs))
                        Box(Modifier.padding(top = KitSpacing.md)) {
                            if (!owned) KitButton(if (state.purchasingId == d.id) "正在购买…" else "获取 · ${d.priceLabel}",{ confirm = "购买" },enabled = token != null && d.priceLabel != "标价未知" && state.purchasingId == null)
                            else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                                    StoreStatusChip("已拥有", Kit.colors.link)
                                    if (isTheme) {
                                        if (saved) StoreStatusChip("已加入皮肤库", Kit.colors.success)
                                    } else if (pluginInfo != null) {
                                        StoreStatusChip(if (installed) "已安装 v${pluginInfo.version}" else "可更新至 v${d.version}", if (installed) Kit.colors.success else Kit.colors.warm)
                                    }
                                }
                                KitButton(if (working) "正在处理…" else if (isTheme) if (saved) "检查并更新藏品" else "下载到皮肤库" else if (installed) "已安装此版本" else if (pluginInfo != null) "更新至 v${d.version}" else "下载并安装插件",{ if (isTheme) acquire(true) else confirm = "安装" }, enabled = !working && (isTheme || !installed))
                                if (saved && key != null) KitTextAction(if (bindings.themeKey == key) "正在使用此皮肤" else "应用此皮肤及关联布局",{ confirm = "应用" }, enabled = bindings.themeKey != key)
                            }
                        }
                        if (result.isNotBlank()) Text(result, style = MaterialTheme.typography.bodySmall, color = Kit.colors.success, modifier = Modifier.padding(top = KitSpacing.xs))
                    } }
                    item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) { listOf("详情","预览","版本","评论").forEach { label -> KitChip(label, tab == label, { tab = label }) } } }
                    when (tab) {
                        "详情" -> item { Column(Modifier.fillMaxWidth()) {
                            KitSectionHeader("项目信息")
                            InfoRow("购买次数", d.purchaseCount.toString())
                            if (d.language.isNotBlank()) InfoRow("语言", d.language)
                            d.upgradeFromId?.let { InfoRow("升级来源", "#$it") }
                            if (d.status.isNotBlank()) InfoRow("状态", d.status)
                        } }
                        "版本" -> {
                            if (versionError.isNotBlank()) item { KitEmpty("版本读取失败",versionError,"重试",{ versionRetry++ }) }
                            items((listOf(seed) + versions).distinctBy { it.id },key = { it.id }) { v ->
                                VersionRow(
                                    name = v.version.ifBlank { "#${v.id}" },
                                    price = v.priceLabel,
                                    current = v.id == selected,
                                ) { selected = v.id; tab = "详情" }
                            }
                        }
                        "预览" -> item { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                            if (preview != null) {
                                KitSectionHeader("主题预览")
                                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                                    listOf("背景" to preview.palette.background, "表面" to preview.palette.surface, "强调" to preview.palette.accent, "文字" to preview.palette.onSurface).forEach { (label, color) ->
                                        Column { Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(color)); Text(label, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted, modifier = Modifier.padding(top = 4.dp)) }
                                    }
                                }
                                Text(preview.description, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                            }
                            if (source.isNotBlank()) SourcePreview(source) else if (owned) KitButton("读取项目内容",{ acquire(false) },enabled = !working) else KitEmpty("尚无公开源码预览","获取后可下载查看。")
                        } }
                        "评论" -> item { MarketComments(selected,token) }
                    }
                }
            }
        }
        if (confirm.isNotBlank() && d != null) MarketConfirm(when (confirm) { "购买" -> "确认获取项目？"; "安装" -> "安装此脚本？"; else -> "应用此皮肤？" },when (confirm) { "购买" -> "${d.marketTitle} · ${d.priceLabel}。获取不会自动下载或启用。"; "安装" -> "安装后保持停用；请在插件管理中检查并启用。"; else -> "将采用已保存的视觉配色与绑定布局。" },"确认",{ confirm = "" },{ val action = confirm; confirm = ""; when (action) { "购买" -> buy(d); "安装" -> acquire(true); else -> key?.let(bindings.onThemeChange) } })
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = KitSpacing.xs), verticalAlignment = Alignment.Top) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted, modifier = Modifier.width(84.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        KitHairline()
    }
}

@Composable
private fun VersionRow(name: String, price: String, current: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = !current, onClick = onClick).padding(vertical = KitSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal)
                Text(price, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            }
            Text(if (current) "正在查看" else "切换", style = MaterialTheme.typography.labelSmall, color = if (current) Kit.colors.muted else Kit.colors.accent)
        }
        KitHairline()
    }
}

@Composable
private fun SourcePreview(raw: String) {
    var page by remember(raw) { mutableIntStateOf(0) }; val span = 2500; val pages = (raw.length + span - 1) / span
    SelectionContainer { Text(raw.substring(page * span, minOf(raw.length,(page + 1) * span)),style = MaterialTheme.typography.bodySmall) }
    if (pages > 1) Row(verticalAlignment = Alignment.CenterVertically) { KitIconAction(KitIcons.ChevronLeft, "上一段", { page-- }, enabled = page > 0); Text("${page + 1}/$pages"); KitIconAction(KitIcons.KeyboardArrowRight, "下一段", { page++ }, enabled = page + 1 < pages) }
}

@Composable
private fun MarketComments(id: Long, token: String?) {
    val api = ExtensionStoreClient.shared; val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(emptyList<ExtensionStoreComment>()) }; var text by rememberSaveable { mutableStateOf("") }; var loading by remember { mutableStateOf(true) }; var posting by remember { mutableStateOf(false) }; var error by remember { mutableStateOf("") }; var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(id,token,retry) { loading = true; error = ""; try { rows = withContext(Dispatchers.IO) { api.getItemComments(id,token) } } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "读取失败" } finally { loading = false } }
    Column(Modifier.fillMaxWidth()) {
        KitSectionHeader("项目评论")
        if (loading) KitEmpty("正在读取…") else if (rows.isEmpty() && error.isBlank()) KitEmpty("还没有评论")
        if (error.isNotBlank()) KitEmpty("评论操作失败",error,"刷新",{ retry++ })
        rows.forEach { comment ->
            Column(Modifier.fillMaxWidth().padding(vertical = KitSpacing.xs)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(comment.nickname.ifBlank { comment.username }.ifBlank { comment.authorId }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (comment.createdAt.isNotBlank()) Text(comment.createdAt, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                }
                Text(comment.content, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
            }
            KitHairline()
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            KitTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(), enabled = !posting, label = "写评论", singleLine = false)
            KitTextAction(
                if (posting) "正在发布…" else "发布评论",
                onClick = { if (token != null && !posting) { posting = true; error = ""; val body = text.trim(); scope.launch { try { val comment = withContext(Dispatchers.IO) { api.postItemComment(token,id,body) }; rows = (listOf(comment) + rows).distinctBy { it.id }; text = "" } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "发布失败" } finally { posting = false } } } },
                enabled = !posting && !loading && token != null && text.isNotBlank(),
            )
        }
    }
}

@Composable
private fun StoreStatusChip(label: String, color: Color) {
    Row(Modifier.background(color.copy(alpha = 0.10f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(5.dp).background(color, RoundedCornerShape(2.5.dp)))
        Text(label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, modifier = Modifier.padding(start = 5.dp))
    }
}

