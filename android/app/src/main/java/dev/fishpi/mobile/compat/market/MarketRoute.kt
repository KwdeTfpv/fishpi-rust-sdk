package dev.fishpi.mobile.compat.market

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.compat.routes.LegacyRouteBindings
import dev.fishpi.mobile.data.ExtensionStoreItem
import dev.fishpi.mobile.feature.extensionstore.ExtensionStoreAction as Action
import dev.fishpi.mobile.feature.extensionstore.ExtensionStoreController
import dev.fishpi.mobile.feature.extensionstore.ExtensionStoreEffect
import dev.fishpi.mobile.feature.extensionstore.StoreFilter
import dev.fishpi.mobile.feature.extensionstore.isTheme
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.market.MarketCard
import dev.fishpi.mobile.ui.market.MarketConfirm
import dev.fishpi.mobile.ui.market.MarketList

internal val ExtensionStoreItem.marketTitle get() = name.ifBlank { identifier }.ifBlank { "项目 #$id" }
internal val ExtensionStoreItem.kind get() = if (isTheme) "主题" else "插件"
internal val ExtensionStoreItem.priceLabel get() = price.trim().toIntOrNull()?.takeIf { it >= 0 }?.let { if (it == 0) "免费" else "$it 积分" } ?: "标价未知"

@Composable
internal fun MarketRoute(bindings: LegacyRouteBindings, onOpenPlugins: () -> Unit, onBack: () -> Unit) {
    key(bindings.session.handle) { AccountMarket(bindings, onOpenPlugins, onBack) }
}

@Composable
private fun AccountMarket(b: LegacyRouteBindings, onOpenPlugins: () -> Unit, back: () -> Unit) {
    val ctl = remember { ExtensionStoreController(b.session.handle, b.onSaveStoreTheme, b.storeThemeInstalled) }
    val s by ctl.state.collectAsState()
    val send = ctl::dispatch
    var editor by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf("主题") }
    var editing by remember { mutableStateOf<ExtensionStoreItem?>(null) }
    var deleting by remember { mutableStateOf<ExtensionStoreItem?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Action.ItemAction?>(null) }
    var localSearch by rememberSaveable(tab) { mutableStateOf("") }
    val exit = {
        if (editor) { editor = false; editing = null }
        else if (s.detail != null) send(Action.CloseDetail)
        else back()
    }
    BackHandler(editor || s.detail != null, exit)
    DisposableEffect(ctl) { onDispose { ctl.close() } }
    LaunchedEffect(ctl) { send(Action.Initialize) }
    LaunchedEffect(ctl) { ctl.effects.collect { when (it) {
        is ExtensionStoreEffect.ShowMessage -> message = it.message
        is ExtensionStoreEffect.ShowError -> message = it.message
        is ExtensionStoreEffect.InstallationFinished -> if (it.failed) FishPiNotifier.error(it.message) else FishPiNotifier.success(it.message)
        ExtensionStoreEffect.UploadFinished -> { editing = null; editor = false; tab = "草稿"; send(Action.LoadDrafts) }
    } } }
    LaunchedEffect(tab) { when (tab) {
        "主题" -> send(Action.ChangeFilter(StoreFilter.Themes))
        "插件" -> send(Action.ChangeFilter(StoreFilter.Plugins))
        "草稿" -> send(Action.LoadDrafts)
    } }
    LaunchedEffect(s.editingDraft) { s.editingDraft?.let { editing = it; editor = true; send(Action.ClearEditingDraft) } }
    LaunchedEffect(s.authError) { s.authError?.let { FishPiNotifier.error(it) } }
    val catalog = tab == "主题" || tab == "插件"
    val query = if (catalog) s.query else localSearch
    val source = when (tab) { "已购" -> s.purchasedItems; "草稿" -> s.drafts; else -> s.items.filter { it.kind == tab } }
    val entries = if (catalog || query.isBlank()) source else source.filter { listOf(it.name,it.identifier,it.author,it.description).any { text -> text.contains(query, ignoreCase = true) } }
    val list = if (tab == "草稿") s.draftsList else s.list
    val scroll = key(tab) { rememberLazyListState() }
    LaunchedEffect(query) { scroll.scrollToItem(0) }
    val detail = s.detail
    when {
        editor -> key(editing?.id) { MarketEditor(editing, tab, s.isUploading, { send(Action.Upload(it)) }, exit) }
        detail != null -> key(detail.seed.id) { MarketDetail(detail, s, send, b.themeKey, b.onThemeChange, exit) }
        else -> MarketList("扩展集市",tab,listOf("主题","插件","已购","草稿"),{ tab = it },query,{ if (catalog) send(Action.ChangeQuery(it)) else localSearch = it },entries.map { item ->
            val f = s.installations[item.id]
            val owned = s.owns(item)
            MarketCard(
                id = item.id,
                title = item.marketTitle,
                subtitle = listOf(item.author, item.version).filter(String::isNotBlank).joinToString(" · "),
                description = item.description,
                badge = item.kind,
                price = item.priceLabel,
                count = item.purchaseCount,
                owned = owned,
                installed = f?.installed == true,
                updatable = f?.updatable == true,
                status = item.status.takeIf { tab == "草稿" }.orEmpty(),
                action = when {
                    tab == "草稿" -> ""
                    s.busyId == item.id -> "正在处理…"
                    f?.updatable == true && owned -> "更新"
                    f?.installed == true && !f.updatable -> "已安装"
                    !owned -> if (item.priceLabel == "免费") "获取" else "购买"
                    else -> "安装"
                },
                actionBusy = s.busyId == item.id,
                actionEnabled = s.busyId == null && tab != "草稿" && f != null &&
                    (!f.installed || f.updatable) && (owned || item.priceLabel != "标价未知"),
            )
        },scroll,s.isAuthenticating || list.isLoading || list.isLoadingMore,list.error,list.canLoadMore && tab != "已购",{
            send(if (tab == "草稿") Action.LoadDrafts else if (s.session == null || s.authError != null) Action.RetryAuth else Action.Refresh)
        },{ send(if (tab == "草稿") Action.LoadMoreDrafts else Action.LoadMore) },{ id ->
            entries.firstOrNull { it.id == id }?.let { send(if (tab == "草稿") Action.OpenDraft(it) else Action.OpenDetail(it)) }
        },{ id ->
            entries.firstOrNull { it.id == id }?.let { item ->
                when {
                    !s.owns(item) -> pending = Action.Purchase(item)
                    item.isTheme -> send(Action.Install(item))
                    else -> pending = Action.Install(item)
                }
            }
        },{ editing = null; editor = true },onOpenPlugins,back,s.session != null) { id ->
            KitTextAction("删除草稿", { deleting = entries.firstOrNull { it.id == id } }, enabled = s.deletingDraftId == null && s.openingDraftId == null, compact = true)
        }
    }
    pending?.let { action -> ConfirmStoreAction(action, { pending = null }, { pending = null; send(action) }) }
    deleting?.let { item -> MarketConfirm("删除草稿？",item.marketTitle,"删除",{ deleting = null },{ deleting = null; send(Action.DeleteDraft(item)) }) }
    message?.let { KitDialog(onDismissRequest = { message = null }, title = "提示", dismissLabel = null, confirmLabel = "知道了", onConfirm = { message = null }) { Text(it) } }
}

@Composable
internal fun ConfirmStoreAction(action: Action.ItemAction, dismiss: () -> Unit, confirm: () -> Unit) {
    when (action) {
        is Action.Purchase -> MarketConfirm("确认获取项目？", "${action.item.marketTitle} · ${action.item.priceLabel}。获取不会自动下载或启用。", "确认", dismiss, confirm)
        is Action.Install -> MarketConfirm("安装此脚本？", "${action.item.marketTitle} · 安装后立即启用；可在插件管理中停用。", "确认", dismiss, confirm)
    }
}
