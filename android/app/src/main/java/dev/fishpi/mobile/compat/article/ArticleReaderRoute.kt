package dev.fishpi.mobile.compat.article

import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitDropdownItem
import dev.fishpi.mobile.ui.kit.KitDropdownMenu
import dev.fishpi.mobile.ui.kit.KitIconButton
import dev.fishpi.mobile.ui.kit.KitIcons

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.domain.article.ArticleReader
import dev.fishpi.mobile.plugin.PluginManager
import dev.fishpi.mobile.ui.article.ArticleReaderPage
import dev.fishpi.mobile.shared.content.safeMarkdownUrl
import dev.fishpi.mobile.ui.content.ContentLinkPage
import dev.fishpi.mobile.compat.content.ReportDialog
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.media.rememberChatAttachmentPicker
import dev.fishpi.mobile.ui.shell.HomeLayout
import java.util.UUID

private class ReaderOwners(val context: Context, val session: AppSession, val refreshActivity: () -> Unit) {
    val routes = LinkedHashMap<String, ArticleReader>(16, .75f, true)
    fun get(route: String, articleId: String, commentId: String?): ArticleReader {
        routes[route]?.let { return it }
        while (routes.size >= 12) routes.remove(routes.keys.first())?.close()
        return ArticleReader(context, session.handle, articleId, session.user.userId, refreshActivity, commentId).also { routes[route] = it }
    }
    fun close() { routes.values.forEach { it.close() }; routes.clear() }
}
private val LocalOwners = staticCompositionLocalOf<ReaderOwners> { error("缺少文章阅读会话") }

@Composable
internal fun ArticleReadersHost(session: AppSession, refreshActivity: () -> Unit, content: @Composable () -> Unit) {
    val app = LocalContext.current.applicationContext
    val owners = remember(session.handle, session.user.userId) { ReaderOwners(app, session, refreshActivity) }
    DisposableEffect(owners) { onDispose { owners.close() } }
    CompositionLocalProvider(LocalOwners provides owners, content = content)
}

@Composable
internal fun ArticleReaderRoute(session: AppSession, articleId: String, pendingTitle: String?, active: Boolean, onOpenUser: (String) -> Unit, onBack: () -> Unit, layout: HomeLayout = HomeLayout.A, commentId: String? = null) {
    val context = LocalContext.current
    val owners = LocalOwners.current
    val route = rememberSaveable(articleId, commentId) { UUID.randomUUID().toString() }
    val reader = remember(owners, route) { owners.get(route, articleId, commentId) }
    val plugins = remember(session.handle) { PluginManager.init(context.applicationContext) }
    var token by remember(reader, active) { mutableStateOf<PluginManager.SceneToken?>(null) }
    DisposableEffect(reader, active) { reader.showReader(active); onDispose { reader.showReader(false) } }
    DisposableEffect(reader, plugins, active) {
        val next = if (active) plugins.acquireSceneToken(session.handle).also { plugins.setSceneFor(it, "article") } else null
        token = next
        onDispose { if (next != null) plugins.releaseSceneToken(next); if (token === next) token = null }
    }
    var link by rememberSaveable { mutableStateOf<String?>(null) }
    var reporting by rememberSaveable(articleId) { mutableStateOf(false) }
    var reportComment by rememberSaveable(articleId) { mutableStateOf<String?>(null) }
    val picker = rememberChatAttachmentPicker(
        draftKey = "comment:$articleId:$route:${reader.reply?.id.orEmpty()}",
        restoring = !active || (reader.detail == null && reader.error == null),
        onPicked = { uri, video ->
            check(reader.canWrite) { "当前无法添加评论附件，请稍后重试" }
            reader.draft.add(uri, video)
        },
        onError = { reader.actionError = it },
    )
    LaunchedEffect(active, reader.actionError) { if (active) reader.actionError?.let { FishPiNotifier.error(it); reader.actionError = null } }
    LaunchedEffect(active, reader.message) { if (active) reader.message?.let { FishPiNotifier.success(it); reader.message = null } }
    ArticleReaderPage(reader, pendingTitle.orEmpty(), layout, onBack, onOpenUser,
        reading = active && link == null && !reporting && reportComment == null,
        onShare = {
            val title = reader.detail?.title.orEmpty()
            runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, title); putExtra(Intent.EXTRA_TEXT, "$title\nhttps://fishpi.cn/article/${android.net.Uri.encode(articleId)}")
            }, "分享帖子")) }.onFailure { reader.actionError = it.message ?: "无法打开系统分享" }
        }, onReport = { reporting = true }, onReportComment = { reportComment = it }, onLink = { link = it }, onGallery = picker::openGallery, onCamera = picker::openCamera, pluginMenu = {
            val entries = plugins.toolbarEntries
            if (entries.any { it.actions.isNotEmpty() }) {
                var expanded by remember { mutableStateOf(false) }
                Box {
                    KitIconButton(KitIcons.Extension, "帖子插件", { expanded = true }, enabled = reader.detail != null && active, tint = Kit.colors.text)
                    KitDropdownMenu(expanded, { expanded = false }) { entries.forEach { entry -> entry.actions.forEach { action ->
                        KitDropdownItem("${entry.title} · ${action.label}", {
                            expanded = false; token?.let { plugins.emitToolbarAction(it, entry.pluginId, entry.id, action.id, reader.pluginContext()) }
                        }, enabled = action.enabled)
                    } } }
                }
            }
        }, emojiTray = { pick -> dev.fishpi.mobile.compat.content.AccountEmojiTray(session.handle, KitSpacing.touch * 5) { emoji ->
            val url = safeMarkdownUrl(emoji.url)
            if (url != null) pick(" ![${emoji.name.replace("]", "")}]($url) ") else reader.actionError = "无效的表情地址"
        } })
    link?.let { ContentLinkPage(it, onDismiss = { link = null }) }
    if (reporting) ReportDialog(session.handle, targetType = 0, targetId = articleId, targetTitle = "帖子", onDismiss = { reporting = false })
    reportComment?.let { id -> ReportDialog(session.handle, targetType = 1, targetId = id, targetTitle = "评论", onDismiss = { reportComment = null }) }
}
