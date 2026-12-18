package dev.fishpi.mobile.compat.market

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import dev.fishpi.mobile.compat.routes.LegacyRouteBindings
import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.feature.extensionstore.*
import dev.fishpi.mobile.feature.extensionstore.ExtensionStoreAction as Action
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.plugin.PluginManager
import dev.fishpi.mobile.ui.market.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.fishpi.mobile.FishPiNotifier

internal val ExtensionStoreItem.marketTitle get() = name.ifBlank { identifier }.ifBlank { "项目 #$id" }
internal val ExtensionStoreItem.kind get() = if (type == ExtensionStoreClient.TypeAppTheme) "主题" else "插件"
internal val ExtensionStoreItem.priceLabel get() = price.trim().toIntOrNull()?.takeIf { it >= 0 }?.let { if (it == 0) "免费" else "$it 积分" } ?: "标价未知"

@Composable
internal fun MarketRoute(bindings: LegacyRouteBindings, onOpenPlugins: () -> Unit, onBack: () -> Unit) {
    key(bindings.session.handle) { AccountMarket(bindings, onOpenPlugins, onBack) }
}

private data class StoreFlags(val owned: Boolean, val installed: Boolean, val updatable: Boolean)

private fun versionParts(value: String): List<Int>? {
    val digits = Regex("\\d+")
        .findAll(value.trim().removePrefix("v").removePrefix("V"))
        .map { it.value.toIntOrNull() ?: 0 }
        .toList()
    return digits.ifEmpty { null }
}

private fun storeIsNewer(store: String, installed: String): Boolean {
    val target = versionParts(store) ?: return false
    val local = versionParts(installed) ?: return false
    for (index in 0 until maxOf(target.size, local.size)) {
        val left = target.getOrElse(index) { 0 }
        val right = local.getOrElse(index) { 0 }
        if (left != right) return left > right
    }
    return false
}

private fun ExtensionStoreItem.storeName(): String = identifier.ifBlank { name }.ifBlank { "store-plugin-$id" }

@Composable
private fun rememberStoreFlags(items: List<ExtensionStoreItem>, purchases: List<ExtensionStoreItem>, bindings: LegacyRouteBindings, revision: Int): Map<Long, StoreFlags> {
    val itemSignature = items.joinToString(",") { "${it.id}:${it.version}" }
    val ownedSignature = purchases.joinToString(",") { it.id.toString() }
    val state = produceState(emptyMap<Long, StoreFlags>(), itemSignature, ownedSignature, bindings.themeKey, revision) {
        value = withContext(Dispatchers.IO) {
            val purchasedIds = purchases.map { it.id }.toSet()
            val manager = PluginManager.get()
            val plugins = runCatching { manager.pluginInfos(bindings.session.handle).associateBy { it.fileName } }.getOrDefault(emptyMap())
            items.associate { item ->
                val theme = item.type == ExtensionStoreClient.TypeAppTheme
                val owned = item.isPurchased || item.id in purchasedIds || item.upgradeFromId?.let { it in purchasedIds } == true
                val fileName = if (theme) "" else manager.storePluginFileName(item.storeName())
                val installed = if (theme) bindings.storeThemeInstalled(item.identifier, item.id) else plugins.containsKey(fileName)
                val updatable = installed && !theme && storeIsNewer(item.version, plugins[fileName]?.version.orEmpty())
                item.id to StoreFlags(owned = owned, installed = installed, updatable = updatable)
            }
        }
    }
    return state.value
}

@Composable
private fun AccountMarket(b: LegacyRouteBindings, onOpenPlugins: () -> Unit, back: () -> Unit) {
    val ctl = remember { ExtensionStoreController(b.session.handle) }
    val s by ctl.state.collectAsState()
    val send = ctl::dispatch
    var page by rememberSaveable { mutableStateOf("") }; var tab by rememberSaveable { mutableStateOf("主题") }
    var detail by remember { mutableStateOf<ExtensionStoreItem?>(null) }; var editing by remember { mutableStateOf<ExtensionStoreItem?>(null) }
    var deleting by remember { mutableStateOf<ExtensionStoreItem?>(null) }; var message by remember { mutableStateOf<String?>(null) }
    var localSearch by rememberSaveable(tab) { mutableStateOf("") }
    val exit = { if (page.isNotBlank()) { page = ""; detail = null; editing = null } else back() }
    BackHandler(page.isNotBlank(), exit)
    DisposableEffect(ctl) { onDispose { ctl.close() } }
    LaunchedEffect(ctl) { send(Action.Initialize) }
    LaunchedEffect(ctl) { ctl.effects.collect { when (it) {
        is ExtensionStoreEffect.ShowMessage -> message = it.message
        is ExtensionStoreEffect.ShowError -> message = it.message
        ExtensionStoreEffect.UploadFinished -> { editing = null; page = ""; tab = "草稿"; send(Action.LoadDrafts) }
    } } }
    LaunchedEffect(tab,s.session) { when (tab) {
        "主题" -> send(Action.ChangeFilter(StoreFilter.Themes)); "插件" -> send(Action.ChangeFilter(StoreFilter.Plugins)); "草稿" -> send(Action.LoadDrafts)
    } }
    LaunchedEffect(s.editingDraft) { s.editingDraft?.let { editing = it; page = "投稿"; send(Action.ClearEditingDraft) } }
    LaunchedEffect(s.authError) { s.authError?.let { FishPiNotifier.error(it) } }
    val catalog = tab == "主题" || tab == "插件"
    val query = if (catalog) s.query else localSearch
    val source = when (tab) { "已购" -> s.purchasedItems; "草稿" -> s.drafts; else -> s.items.filter { it.kind == tab } }
    val entries = if (catalog || query.isBlank()) source else source.filter { listOf(it.name,it.identifier,it.author,it.description).any { text -> text.contains(query, ignoreCase = true) } }
    val list = if (tab == "草稿") s.draftsList else s.list
    var storeRevision by remember { mutableIntStateOf(0) }
    val flags = rememberStoreFlags(entries, s.purchasedItems, b, storeRevision)
    val storeApi = ExtensionStoreClient.shared
    val storeScope = rememberCoroutineScope()
    var busyId by remember { mutableStateOf<Long?>(null) }
    val quickInstall: (ExtensionStoreItem) -> Unit = { item ->
        if (busyId == null) {
            busyId = item.id
            storeScope.launch {
                try {
                    val code = withContext(Dispatchers.IO) { storeApi.downloadItemContent(item) }
                    if (code.isBlank()) {
                        FishPiNotifier.error("下载内容为空")
                    } else if (item.type == ExtensionStoreClient.TypeAppTheme) {
                        b.onSaveStoreTheme(item.identifier, item.id, code).getOrThrow()
                        FishPiNotifier.success("已加入皮肤库，尚未应用")
                        storeRevision++
                    } else {
                        val name = item.storeName()
                        PluginManager.get().installStore(b.session.handle, name, code)
                        FishPiNotifier.success("已安装并启用")
                        storeRevision++
                    }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { FishPiNotifier.error(e.message ?: "操作失败") } finally { busyId = null }
            }
        }
    }
    val scroll = key(tab) { rememberLazyListState() }
    LaunchedEffect(query) { scroll.scrollToItem(0) }
    when {
        page == "投稿" -> key(editing?.id) { MarketEditor(editing, tab, s.isUploading, { send(Action.Upload(it)) }, exit) }
        page == "详情" && detail != null -> key(detail!!.id) { MarketDetail(b, checkNotNull(detail), s, { send(Action.Purchase(it)) }, exit) }
        else -> MarketList("扩展集市",tab,listOf("主题","插件","已购","草稿"),{ tab = it },query,{ if (catalog) send(Action.ChangeQuery(it)) else localSearch = it },entries.map { item ->
            val f = flags[item.id]
            MarketCard(
                id = item.id,
                title = item.marketTitle,
                subtitle = listOf(item.author, item.version).filter(String::isNotBlank).joinToString(" · "),
                description = item.description,
                badge = item.kind,
                price = item.priceLabel,
                count = item.purchaseCount,
                owned = f?.owned == true,
                installed = f?.installed == true,
                updatable = f?.updatable == true,
                status = item.status.takeIf { tab == "草稿" }.orEmpty(),
                action = when {
                    tab == "草稿" -> ""
                    f?.updatable == true -> "更新"
                    f?.installed == true -> "已安装"
                    f?.owned != true -> if (item.priceLabel == "免费") "获取" else "购买"
                    else -> "安装"
                },
                actionBusy = busyId == item.id,
                actionEnabled = busyId == null && when {
                    tab == "草稿" -> false
                    f?.updatable == true -> true
                    f?.installed == true -> false
                    else -> true
                },
            )
        },scroll,s.isAuthenticating || list.isLoading || list.isLoadingMore,list.error,list.canLoadMore && tab != "已购",{
            send(if (s.session == null || s.authError != null) Action.RetryAuth else if (tab == "草稿") Action.LoadDrafts else Action.Refresh)
        },{ send(if (tab == "草稿") Action.LoadMoreDrafts else Action.LoadMore) },{ id -> entries.firstOrNull { it.id == id }?.let { if (tab == "草稿") send(Action.OpenDraft(it)) else { detail = it; page = "详情" } } },{ id -> entries.firstOrNull { it.id == id }?.let { item -> if (flags[item.id]?.owned == true) quickInstall(item) else send(Action.Purchase(item)) } },{ editing = null; page = "投稿" },onOpenPlugins,back,s.session != null) { id ->
            KitTextAction("删除草稿", { deleting = entries.firstOrNull { it.id == id } }, enabled = s.deletingDraftId == null && s.openingDraftId == null, compact = true)
        }
    }
    deleting?.let { item -> MarketConfirm("删除草稿？",item.marketTitle,"删除",{ deleting = null },{ deleting = null; send(Action.DeleteDraft(item)) }) }
    message?.let { KitDialog(onDismissRequest = { message = null }, title = "提示", dismissLabel = null, confirmLabel = "知道了", onConfirm = { message = null }) { Text(it) } }
}
