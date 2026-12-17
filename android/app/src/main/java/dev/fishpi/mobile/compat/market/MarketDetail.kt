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
import dev.fishpi.mobile.*
import dev.fishpi.mobile.compat.routes.LegacyRouteBindings
import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.feature.extensionstore.ExtensionStoreState
import dev.fishpi.mobile.plugin.*
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.market.MarketConfirm
import dev.fishpi.mobile.ui.preferences.PrefSection
import kotlinx.coroutines.*

@Composable
internal fun MarketDetail(bindings: LegacyRouteBindings, seed: ExtensionStoreItem, state: ExtensionStoreState, buy: (ExtensionStoreItem) -> Unit, back: () -> Unit) {
    val api = ExtensionStoreClient.shared; val token = state.session?.accessToken
    var selected by rememberSaveable { mutableLongStateOf(seed.id) }; var tab by rememberSaveable { mutableStateOf("详情") }
    val tabs = listOf("详情", "预览", "版本", "评论")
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
                    else { PluginManager.get().installStore(bindings.session.handle, pluginName, code); installed = true; result = "已安装并启用" }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { result = "操作失败：${e.message ?: "请求失败"}" } finally { working = false }
            }
        }
        KitPageColumn {
            KitTopBar("项目详情",back)
            LazyColumn(contentPadding = PaddingValues(horizontal = Kit.sizes.page, vertical = KitSpacing.md), verticalArrangement = Arrangement.spacedBy(KitSpacing.lg)) {
                if (loadError.isNotBlank()) item { KitEmpty("详情加载失败",loadError,"重试",{ retry++ }) }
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
                            if (!owned) KitButton(if (state.purchasingId == d.id) "正在购买…" else "获取 · ${d.priceLabel}", { confirm = "购买" }, Modifier.fillMaxWidth(), enabled = token != null && d.priceLabel != "标价未知" && state.purchasingId == null)
                            else {
                                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                                    KitBadge("已拥有", Kit.colors.link)
                                    if (isTheme) {
                                        if (saved) KitBadge("已加入皮肤库", Kit.colors.success)
                                    } else if (pluginInfo != null) {
                                        KitBadge(if (installed) "已安装 v${pluginInfo.version}" else "可更新至 v${d.version}", if (installed) Kit.colors.success else Kit.colors.warm)
                                    }
                                }
                                KitButton(if (working) "正在处理…" else if (isTheme) if (saved) "检查并更新藏品" else "下载到皮肤库" else if (installed) "已安装此版本" else if (pluginInfo != null) "更新至 v${d.version}" else "下载并安装插件", { if (isTheme) acquire(true) else confirm = "安装" }, Modifier.fillMaxWidth(), enabled = !working && (isTheme || !installed))
                                if (saved && key != null) KitButton(if (bindings.themeKey == key) "正在使用此皮肤" else "应用此皮肤及关联布局", { confirm = "应用" }, Modifier.fillMaxWidth(), enabled = bindings.themeKey != key, prominent = false)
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
                            if (versionError.isNotBlank()) item { KitEmpty("版本读取失败",versionError,"重试",{ versionRetry++ }) }
                            item {
                                val all = (listOf(seed) + versions).distinctBy { it.id }
                                PrefSection("版本记录") {
                                    Column(Modifier.fillMaxWidth()) {
                                        all.forEach { v ->
                                            VersionRow(
                                                name = v.version.ifBlank { "#${v.id}" },
                                                price = v.priceLabel,
                                                current = v.id == selected,
                                            ) { selected = v.id; tab = "详情" }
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
                                else if (owned) KitButton("读取项目内容",{ acquire(false) }, Modifier.fillMaxWidth(), enabled = !working)
                                else KitEmpty("尚无公开源码预览","获取后可下载查看。")
                            }
                        }
                        "评论" -> item {
                            PrefSection("项目评论") { MarketComments(selected, token) }
                        }
                    }
                }
            }
        }
        if (confirm.isNotBlank() && d != null) MarketConfirm(when (confirm) { "购买" -> "确认获取项目？"; "安装" -> "安装此脚本？"; else -> "应用此皮肤？" },when (confirm) { "购买" -> "${d.marketTitle} · ${d.priceLabel}。获取不会自动下载或启用。"; "安装" -> "安装后立即启用；可在插件管理中停用。"; else -> "将采用已保存的视觉配色与绑定布局。" },"确认",{ confirm = "" },{ val action = confirm; confirm = ""; when (action) { "购买" -> buy(d); "安装" -> acquire(true); else -> key?.let(bindings.onThemeChange) } })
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
private fun MarketComments(id: Long, token: String?) {
    val api = ExtensionStoreClient.shared; val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(emptyList<ExtensionStoreComment>()) }; var text by rememberSaveable { mutableStateOf("") }; var loading by remember { mutableStateOf(true) }; var posting by remember { mutableStateOf(false) }; var error by remember { mutableStateOf("") }; var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(id,token,retry) { loading = true; error = ""; try { rows = withContext(Dispatchers.IO) { api.getItemComments(id,token) } } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "读取失败" } finally { loading = false } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        if (loading) KitEmpty("正在读取…") else if (rows.isEmpty() && error.isBlank()) KitEmpty("还没有评论")
        if (error.isNotBlank()) KitEmpty("评论操作失败",error,"刷新",{ retry++ })
        rows.forEach { comment ->
            Column(Modifier.fillMaxWidth().padding(vertical = KitSpacing.sm), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Text(comment.nickname.ifBlank { comment.username }.ifBlank { comment.authorId }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Kit.colors.text, modifier = Modifier.weight(1f))
                    if (comment.createdAt.isNotBlank()) Text(comment.createdAt, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                }
                Text(comment.content, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
            }
            KitHairline()
        }
        KitTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(), enabled = !posting, label = "写评论", singleLine = false)
        KitButton(
            if (posting) "正在发布…" else "发布评论",
            onClick = { if (token != null && !posting) { posting = true; error = ""; val body = text.trim(); scope.launch { try { val comment = withContext(Dispatchers.IO) { api.postItemComment(token,id,body) }; rows = (listOf(comment) + rows).distinctBy { it.id }; text = "" } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "发布失败" } finally { posting = false } } } },
            modifier = Modifier.fillMaxWidth(),
            enabled = !posting && !loading && token != null && text.isNotBlank(),
            prominent = false,
        )
    }
}
