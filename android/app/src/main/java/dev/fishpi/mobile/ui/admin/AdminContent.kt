package dev.fishpi.mobile.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.data.AdminAccount
import dev.fishpi.mobile.data.AdminArticle
import dev.fishpi.mobile.data.AdminBreezemoon
import dev.fishpi.mobile.data.AdminComment
import dev.fishpi.mobile.data.AdminDomain
import dev.fishpi.mobile.data.AdminMilestone
import dev.fishpi.mobile.data.AdminRepeaterEntry
import dev.fishpi.mobile.data.AdminReservedWord
import dev.fishpi.mobile.data.AdminTag
import dev.fishpi.mobile.domain.command.CommandKeyStore
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitBadge
import dev.fishpi.mobile.ui.kit.KitButton
import dev.fishpi.mobile.ui.kit.KitCheckRow
import dev.fishpi.mobile.ui.kit.KitConfirmDialog
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitDropdownItem
import dev.fishpi.mobile.ui.kit.KitDropdownMenu
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitErrorCard
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitInlineLoading
import dev.fishpi.mobile.ui.kit.KitPageCrossfade
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitTextField
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.preferences.PrefSection
import dev.fishpi.mobile.ui.shell.HomeLayout
import dev.fishpi.mobile.ui.shell.LocalHomeLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class AdminSection(
    val key: String,
    val title: String,
    val detail: String,
    val icon: ImageVector,
)

internal val AdminSections = listOf(
    AdminSection("articles", "帖子管理", "搜索、编辑、置顶与删除帖子", KitIcons.Article),
    AdminSection("comments", "评论管理", "屏蔽、编辑可见性与删除评论", KitIcons.ChatBubbleOutline),
    AdminSection("breezemoons", "清风明月", "审核与删除清风明月", KitIcons.Air),
    AdminSection("milestones", "大事记", "编辑与删除社区大事记", KitIcons.History),
    AdminSection("repeater", "复读管理", "鱼排复读内容与状态", KitIcons.Inbox),
    AdminSection("tags", "标签管理", "新建、编辑与清理标签", KitIcons.Tag),
    AdminSection("domains", "领域管理", "新建、编辑与删除领域", KitIcons.FolderOpen),
    AdminSection("reservedWords", "保留词", "维护注册保留词", KitIcons.Code),
)

private val ArticleStatusLabels = listOf("全部", "正常", "屏蔽", "锁定")
private val ArticleStatusValues = listOf(-1, 0, 1, 2)
private val ArticleKindLabels = listOf("全部", "普通", "讨论", "同城广播", "思绪", "问答", "长文")
private val ArticleKindValues = listOf(-1, 0, 1, 2, 3, 5, 6)
private val ArticleEditorKindLabels = listOf("普通", "讨论", "同城广播", "思绪", "问答", "长文")
private val ArticleEditorKindValues = listOf(0, 1, 2, 3, 5, 6)
private val StatementLabels = listOf("无声明", "版权声明")
private val ModerationLabels = listOf("全部", "正常", "屏蔽")
private val ModerationValues = listOf(-1, 0, 1)
private val RepeaterKinds = listOf("joke", "kfc", "fish")
private val RepeaterKindLabels = listOf("段子 joke", "肯德基 kfc", "鱼 fish")
private val MilestoneStatusLabels = listOf("不变", "正常", "下线")
private val MilestoneStatusValues = listOf(-1, 0, 1)

private val DialogMaxHeight = 520.dp

private fun stamp(millis: Long): String =
    if (millis <= 0L) "—" else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))

private fun decoded(value: String?): String? =
    value?.takeIf(String::isNotBlank)?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }

@Composable
internal fun AdminContentRoute(
    account: AdminAccount,
    keys: CommandKeyStore,
    section: String,
    onBack: () -> Unit,
) {
    when (section) {
        "articles" -> AdminArticles(account, keys, onBack)
        "comments" -> AdminComments(account, keys, onBack)
        "breezemoons" -> AdminBreezemoons(account, keys, onBack)
        "milestones" -> AdminMilestones(account, keys, onBack)
        "repeater" -> AdminRepeater(account, keys, onBack)
        "tags" -> AdminTags(account, keys, onBack)
        "domains" -> AdminDomains(account, keys, onBack)
        else -> AdminReservedWords(account, keys, onBack)
    }
}

@Composable
private fun AdminListPage(
    title: String,
    onBack: () -> Unit,
    keyword: String,
    onKeyword: (String) -> Unit,
    keywordHint: String,
    statusLabels: List<String>? = null,
    statusIndex: Int = 0,
    onStatus: (Int) -> Unit = {},
    typeLabels: List<String>? = null,
    typeIndex: Int = 0,
    onType: (Int) -> Unit = {},
    loading: Boolean,
    error: String?,
    retry: () -> Unit,
    more: Boolean,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    emptyText: String,
    count: Int,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    notice: String? = null,
    content: LazyListScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        KitTopBar(title, onBack = onBack, actions = {
            if (secondaryLabel != null && onSecondary != null) {
                KitTextAction(secondaryLabel, onSecondary, compact = true)
            }
            if (actionLabel != null && onAction != null) {
                KitTextAction(actionLabel, onAction, compact = true)
            }
        })
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.xs),
        ) {
            KitTextField(
                keyword,
                onKeyword,
                modifier = Modifier.fillMaxWidth(),
                placeholder = keywordHint,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (statusLabels != null) StatusMenu(statusLabels, statusIndex, onStatus)
                if (typeLabels != null) {
                    Spacer(Modifier.width(KitSpacing.sm))
                    StatusMenu(typeLabels, typeIndex, onType)
                }
                Spacer(Modifier.weight(1f))
                Text("$count 条", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
            }
            notice?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Kit.colors.link)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            KitPageCrossfade(loading && count == 0 && error == null, "正在读取内容") {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = Kit.sizes.page,
                        end = Kit.sizes.page,
                        bottom = KitSpacing.xl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(KitSpacing.xs),
                ) {
                    error?.let { message ->
                        item(key = "error") { KitErrorCard("读取失败", message, onRetry = retry) }
                    }
                    if (count == 0 && error == null && !loading) {
                        item(key = "empty") { KitEmpty(emptyText, null) }
                    }
                    content()
                    if (more) {
                        item(key = "more") {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                if (loadingMore) {
                                    KitInlineLoading("正在加载")
                                } else {
                                    KitButton("加载更多", onLoadMore, prominent = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminRowCard(
    title: String,
    subtitle: String,
    meta: String,
    badge: String? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = KitSpacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Kit.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (badge != null) {
                Spacer(Modifier.width(KitSpacing.sm))
                KitBadge(badge)
            }
        }
        if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        Row(Modifier.padding(top = KitSpacing.xs), horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm), content = actions)
        Box(Modifier.padding(top = KitSpacing.sm)) { KitHairline() }
    }
}

@Composable
private fun StatusMenu(labels: List<String>, index: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        KitTextAction(labels.getOrElse(index) { labels.first() }, { open = true }, compact = true)
        KitDropdownMenu(open, { open = false }) {
            labels.forEachIndexed { i, label ->
                KitDropdownItem(label, onClick = {
                    onSelect(i)
                    open = false
                })
            }
        }
    }
}

@Composable
private fun AdminArticles(account: AdminAccount, keys: CommandKeyStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var keyword by remember { mutableStateOf("") }
    var status by remember { mutableIntStateOf(0) }
    var kind by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<List<AdminArticle>>(emptyList()) }
    var page by remember { mutableStateOf(1L) }
    var more by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var detailId by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<AdminArticle?>(null) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var reindexTarget by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<AdminArticle?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(status, kind, reload) {
        loading = true
        error = null
        try {
            val result = account.articles(keyword.trim(), ArticleStatusValues[status], ArticleKindValues[kind], 1)
            rows = result.rows
            page = result.page
            more = result.more
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "帖子读取失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(keyword) {
        if (keyword.isNotEmpty()) {
            kotlinx.coroutines.delay(350)
            reload++
        }
    }

    LaunchedEffect(detailId) {
        val id = detailId ?: return@LaunchedEffect
        try {
            detail = account.articleDetail(id)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "帖子详情读取失败"
            detailId = null
        }
    }

    fun loadMore() {
        if (loadingMore || !more) return
        loadingMore = true
        scope.launch {
            try {
                val result = account.articles(keyword.trim(), ArticleStatusValues[status], ArticleKindValues[kind], (page + 1).toInt())
                rows = rows + result.rows
                page = result.page
                more = result.more
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "帖子读取失败"
            } finally {
                loadingMore = false
            }
        }
    }

    fun pin(article: AdminArticle, pin: Boolean) {
        val parts = listOf("article", if (pin) "pin" else "unpin", article.id)
        val key = keys.key(parts)
        busy = article.id
        scope.launch {
            try {
                account.articlePin(key, article.id, pin)
                keys.clear(parts, key)
                rows = rows.map { if (it.id == article.id) it.copy(stick = if (pin) 1 else 0) else it }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "操作失败"
            } finally {
                busy = null
            }
        }
    }

    fun remove(article: AdminArticle) {
        val parts = listOf("article", "remove", article.id)
        val key = keys.key(parts)
        busy = article.id
        scope.launch {
            try {
                account.articleRemove(key, article.id)
                keys.clear(parts, key)
                rows = rows.filterNot { it.id == article.id }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "删除失败"
            } finally {
                busy = null
            }
        }
    }

    fun reindex(id: String) {
        val parts = listOf("article", "reindex", id.ifEmpty { "all" })
        val key = keys.key(parts)
        scope.launch {
            try {
                val task = account.articleReindex(key, id)
                keys.clear(parts, key)
                notice = if (task == null) {
                    "服务端未受理索引重建"
                } else {
                    "索引重建已提交（任务 ${task.taskId}），稍后生效"
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "索引重建提交失败"
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        AdminListPage(
        title = "帖子管理",
        onBack = onBack,
        keyword = keyword,
        onKeyword = { keyword = it },
        keywordHint = "搜索标题或作者",
        statusLabels = ArticleStatusLabels,
        statusIndex = status,
        onStatus = { status = it },
        typeLabels = ArticleKindLabels,
        typeIndex = kind,
        onType = { kind = it },
        loading = loading,
        error = error,
        retry = { reload++ },
        more = more,
        loadingMore = loadingMore,
        onLoadMore = ::loadMore,
        emptyText = "暂无帖子",
        count = rows.size,
        notice = notice,
        actionLabel = "新增",
        onAction = { creating = true },
        secondaryLabel = "全站索引",
        onSecondary = { reindexTarget = "" },
    ) {
        items(rows, key = { it.id }) { article ->
            AdminRowCard(
                title = article.title,
                subtitle = "${article.authorNickname?.takeIf(String::isNotBlank) ?: article.authorName} · ${article.typeLabel}",
                meta = "浏览 ${article.viewCount} · 评论 ${article.commentCount} · ${stamp(article.createdTime)}",
                badge = article.statusLabel,
                actions = {
                    KitTextAction("详情", { detailId = article.id }, compact = true)
                    KitTextAction("编辑", { editingId = article.id }, compact = true)
                    KitTextAction(if (article.stick > 0) "取消置顶" else "置顶", { pin(article, article.stick <= 0) }, compact = true)
                    KitTextAction(if (busy == article.id) "处理中…" else "删除", { confirmDelete = article }, compact = true)
                },
            )
        }
    }

    detail?.let { article ->
        AdminArticleDetailDialog(
            article = article,
            onDismiss = {
                detail = null
                detailId = null
            },
            onEdit = {
                editingId = article.id
                detail = null
                detailId = null
            },
            onReindex = { reindexTarget = article.id },
        )
    }

    confirmDelete?.let { article ->
        KitConfirmDialog(
            title = "删除帖子",
            text = article.title,
            confirmLabel = "删除",
            onDismissRequest = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                remove(article)
            },
        )
    }
    reindexTarget?.let { target ->
        KitConfirmDialog(
            title = if (target.isEmpty()) "重建全站索引" else "重建此帖索引",
            text = if (target.isEmpty()) {
                "将提交全站文章索引重建任务，完成前搜索结果可能不完整。"
            } else {
                "将提交该帖的索引重建任务。"
            },
            confirmLabel = "提交",
            onDismissRequest = { reindexTarget = null },
            onConfirm = {
                val id = target
                reindexTarget = null
                reindex(id)
            },
        )
    }
        editingId?.let { id ->
            AdminArticleEditorPage(
                account = account,
                keys = keys,
                articleId = id,
                onBack = { editingId = null },
                onSaved = {
                    editingId = null
                    notice = "已保存帖子"
                    reload++
                },
            )
        }
        if (creating) {
            AdminArticleEditorPage(
                account = account,
                keys = keys,
                articleId = null,
                onBack = { creating = false },
                onSaved = {
                    creating = false
                    notice = "已新增帖子"
                    reload++
                },
            )
        }
    }
}

@Composable
private fun AdminComments(account: AdminAccount, keys: CommandKeyStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var keyword by remember { mutableStateOf("") }
    var status by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<List<AdminComment>>(emptyList()) }
    var page by remember { mutableStateOf(1L) }
    var more by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<AdminComment?>(null) }
    var editing by remember { mutableStateOf<AdminComment?>(null) }
    var confirmDelete by remember { mutableStateOf<AdminComment?>(null) }

    LaunchedEffect(status, reload) {
        loading = true
        error = null
        try {
            val result = account.comments(keyword.trim(), ModerationValues[status], "", 1)
            rows = result.rows
            page = result.page
            more = result.more
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "评论读取失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(keyword) {
        if (keyword.isNotEmpty()) {
            kotlinx.coroutines.delay(350)
            reload++
        }
    }

    fun loadMore() {
        if (loadingMore || !more) return
        loadingMore = true
        scope.launch {
            try {
                val result = account.comments(keyword.trim(), ModerationValues[status], "", (page + 1).toInt())
                rows = rows + result.rows
                page = result.page
                more = result.more
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "评论读取失败"
            } finally {
                loadingMore = false
            }
        }
    }

    fun remove(comment: AdminComment) {
        val parts = listOf("comment", "remove", comment.id)
        val key = keys.key(parts)
        scope.launch {
            try {
                account.commentRemove(key, comment.id)
                keys.clear(parts, key)
                rows = rows.filterNot { it.id == comment.id }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "删除失败"
            }
        }
    }

    AdminListPage(
        title = "评论管理",
        onBack = onBack,
        keyword = keyword,
        onKeyword = { keyword = it },
        keywordHint = "搜索评论内容",
        statusLabels = ModerationLabels,
        statusIndex = status,
        onStatus = { status = it },
        loading = loading,
        error = error,
        retry = { reload++ },
        more = more,
        loadingMore = loadingMore,
        onLoadMore = ::loadMore,
        emptyText = "暂无评论",
        count = rows.size,
    ) {
        items(rows, key = { it.id }) { comment ->
            AdminRowCard(
                title = comment.preview.ifBlank { comment.content },
                subtitle = "帖子 · ${comment.articleTitle}",
                meta = "${comment.authorNickname?.takeIf(String::isNotBlank) ?: comment.authorName} · ${stamp(comment.createdTime)}",
                badge = comment.statusLabel,
                actions = {
                    KitTextAction("详情", { detail = comment }, compact = true)
                    KitTextAction("编辑", { editing = comment }, compact = true)
                    KitTextAction("删除", { confirmDelete = comment }, compact = true)
                },
            )
        }
    }

    detail?.let { comment ->
        KitDialog(
            onDismissRequest = { detail = null },
            title = "评论详情",
            dismissLabel = "关闭",
        ) {
        Column(Modifier.heightIn(max = DialogMaxHeight).verticalScroll(rememberScrollState())) {
            Text(comment.content, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
                Spacer(Modifier.width(KitSpacing.sm))
                Text(
                    "帖子：${comment.articleTitle}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
                Text(
                    "${comment.authorNickname?.takeIf(String::isNotBlank) ?: comment.authorName} · ${comment.statusLabel} · ${comment.statusLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
                comment.ip?.let { Text("IP：$it", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted) }
            }
        }
    }

    editing?.let { comment ->
        CommentEditDialog(
            comment = comment,
            onDismiss = { editing = null },
            onSave = { statusIndex, visibleIndex ->
                val parts = listOf("comment", "edit", comment.id)
                val key = keys.key(parts)
                scope.launch {
                    try {
                        account.commentEdit(
                            key = key,
                            id = comment.id,
                            content = "",
                            status = ModerationValues[statusIndex],
                            visible = visibleIndex,
                            good = "",
                            bad = "",
                        )
                        keys.clear(parts, key)
                        editing = null
                        reload++
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        error = failure.message ?: "保存失败"
                    }
                }
            },
        )
    }

    confirmDelete?.let { comment ->
        KitConfirmDialog(
            title = "删除评论",
            text = comment.preview.ifBlank { comment.content },
            confirmLabel = "删除",
            onDismissRequest = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                remove(comment)
            },
        )
    }
}

@Composable
private fun AdminBreezemoons(account: AdminAccount, keys: CommandKeyStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var keyword by remember { mutableStateOf("") }
    var status by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<List<AdminBreezemoon>>(emptyList()) }
    var page by remember { mutableStateOf(1L) }
    var more by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<AdminBreezemoon?>(null) }
    var confirmDelete by remember { mutableStateOf<AdminBreezemoon?>(null) }

    LaunchedEffect(status, reload) {
        loading = true
        error = null
        try {
            val result = account.breezemoons(keyword.trim(), ModerationValues[status], "", 1)
            rows = result.rows
            page = result.page
            more = result.more
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "清风明月读取失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(keyword) {
        if (keyword.isNotEmpty()) {
            kotlinx.coroutines.delay(350)
            reload++
        }
    }

    fun loadMore() {
        if (loadingMore || !more) return
        loadingMore = true
        scope.launch {
            try {
                val result = account.breezemoons(keyword.trim(), ModerationValues[status], "", (page + 1).toInt())
                rows = rows + result.rows
                page = result.page
                more = result.more
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "清风明月读取失败"
            } finally {
                loadingMore = false
            }
        }
    }

    fun remove(moon: AdminBreezemoon) {
        val parts = listOf("breezemoon", "remove", moon.id)
        val key = keys.key(parts)
        scope.launch {
            try {
                account.breezemoonRemove(key, moon.id)
                keys.clear(parts, key)
                rows = rows.filterNot { it.id == moon.id }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "删除失败"
            }
        }
    }

    AdminListPage(
        title = "清风明月",
        onBack = onBack,
        keyword = keyword,
        onKeyword = { keyword = it },
        keywordHint = "搜索内容或作者",
        statusLabels = ModerationLabels,
        statusIndex = status,
        onStatus = { status = it },
        loading = loading,
        error = error,
        retry = { reload++ },
        more = more,
        loadingMore = loadingMore,
        onLoadMore = ::loadMore,
        emptyText = "暂无清风明月",
        count = rows.size,
    ) {
        items(rows, key = { it.id }) { moon ->
            AdminRowCard(
                title = moon.content,
                subtitle = "${moon.authorNickname?.takeIf(String::isNotBlank) ?: moon.authorName} · ${moon.city ?: "未知"}",
                meta = stamp(moon.created),
                badge = moon.statusLabel,
                actions = {
                    KitTextAction("编辑", { editing = moon }, compact = true)
                    KitTextAction("删除", { confirmDelete = moon }, compact = true)
                },
            )
        }
    }

    editing?.let { moon ->
        BreezemoonEditDialog(
            moon = moon,
            onDismiss = { editing = null },
            onSave = { content, statusIndex ->
                val parts = listOf("breezemoon", "edit", moon.id)
                val key = keys.key(parts)
                scope.launch {
                    try {
                        account.breezemoonEdit(key, moon.id, content, ModerationValues[statusIndex])
                        keys.clear(parts, key)
                        editing = null
                        reload++
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        error = failure.message ?: "保存失败"
                    }
                }
            },
        )
    }

    confirmDelete?.let { moon ->
        KitConfirmDialog(
            title = "删除清风明月",
            text = moon.content,
            confirmLabel = "删除",
            onDismissRequest = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                remove(moon)
            },
        )
    }
}

@Composable
private fun AdminMilestones(account: AdminAccount, keys: CommandKeyStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var keyword by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<AdminMilestone>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<AdminMilestone?>(null) }
    var confirmDelete by remember { mutableStateOf<AdminMilestone?>(null) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            rows = account.milestones().rows
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "大事记读取失败"
        } finally {
            loading = false
        }
    }

    fun remove(milestone: AdminMilestone) {
        val parts = listOf("milestone", "remove", milestone.id)
        val key = keys.key(parts)
        scope.launch {
            try {
                account.milestoneRemove(key, milestone.id)
                keys.clear(parts, key)
                rows = rows.filterNot { it.id == milestone.id }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "删除失败"
            }
        }
    }

    val visible = rows.filter { it.title.contains(keyword, true) || it.content.contains(keyword, true) }

    AdminListPage(
        title = "大事记",
        onBack = onBack,
        keyword = keyword,
        onKeyword = { keyword = it },
        keywordHint = "搜索标题或内容",
        loading = loading,
        error = error,
        retry = { reload++ },
        more = false,
        loadingMore = false,
        onLoadMore = {},
        emptyText = "暂无大事记",
        count = visible.size,
    ) {
        items(visible, key = { it.id }) { milestone ->
            AdminRowCard(
                title = milestone.title,
                subtitle = milestone.content,
                meta = stamp(milestone.date),
                badge = "状态 ${milestone.status}",
                actions = {
                    KitTextAction("编辑", { editing = milestone }, compact = true)
                    KitTextAction("删除", { confirmDelete = milestone }, compact = true)
                },
            )
        }
    }

    editing?.let { milestone ->
        MilestoneEditDialog(
            milestone = milestone,
            onDismiss = { editing = null },
            onSave = { title, content, link, date, endDate, statusIndex ->
                val parts = listOf("milestone", "edit", milestone.id)
                val key = keys.key(parts)
                scope.launch {
                    try {
                        account.milestoneEdit(
                            key = key,
                            id = milestone.id,
                            title = title,
                            content = content,
                            link = link,
                            date = date,
                            endDate = endDate,
                            status = MilestoneStatusValues[statusIndex],
                        )
                        keys.clear(parts, key)
                        editing = null
                        reload++
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        error = failure.message ?: "保存失败"
                    }
                }
            },
        )
    }

    confirmDelete?.let { milestone ->
        KitConfirmDialog(
            title = "删除大事记",
            text = milestone.title,
            confirmLabel = "删除",
            onDismissRequest = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                remove(milestone)
            },
        )
    }
}

@Composable
private fun AdminRepeater(account: AdminAccount, keys: CommandKeyStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<AdminRepeaterEntry>>(emptyList()) }
    var page by remember { mutableStateOf(1L) }
    var more by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<AdminRepeaterEntry?>(null) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            val result = account.repeaters(1)
            rows = result.rows
            page = result.page
            more = result.more
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "复读内容读取失败"
        } finally {
            loading = false
        }
    }

    fun loadMore() {
        if (loadingMore || !more) return
        loadingMore = true
        scope.launch {
            try {
                val result = account.repeaters((page + 1).toInt())
                rows = rows + result.rows
                page = result.page
                more = result.more
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "复读内容读取失败"
            } finally {
                loadingMore = false
            }
        }
    }

    fun remove(item: AdminRepeaterEntry) {
        val parts = listOf("repeater", "remove", item.id)
        val key = keys.key(parts)
        scope.launch {
            try {
                account.removeRepeater(key, item.id)
                keys.clear(parts, key)
                rows = rows.filterNot { it.id == item.id }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "删除失败"
            }
        }
    }

    AdminListPage(
        title = "复读管理",
        onBack = onBack,
        keyword = "",
        onKeyword = {},
        keywordHint = "",
        loading = loading,
        error = error,
        retry = { reload++ },
        more = more,
        loadingMore = loadingMore,
        onLoadMore = ::loadMore,
        emptyText = "暂无复读内容",
        count = rows.size,
        actionLabel = "添加",
        onAction = { adding = true },
    ) {
        items(rows, key = { it.id }) { item ->
            AdminRowCard(
                title = item.content,
                subtitle = item.kind,
                meta = stamp(item.createdTime),
                badge = "状态 ${item.status}",
                actions = { KitTextAction("删除", { confirmDelete = item }, compact = true) },
            )
        }
    }

    if (adding) {
        RepeaterAddDialog(
            onDismiss = { adding = false },
            onSave = { kind, content ->
                val parts = listOf("repeater", "add", kind, content.hashCode().toString())
                val key = keys.key(parts)
                scope.launch {
                    try {
                        account.addRepeater(key, kind, content)
                        keys.clear(parts, key)
                        adding = false
                        reload++
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        error = failure.message ?: "添加失败"
                    }
                }
            },
        )
    }

    confirmDelete?.let { item ->
        KitConfirmDialog(
            title = "删除复读内容",
            text = item.content,
            confirmLabel = "删除",
            onDismissRequest = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                remove(item)
            },
        )
    }
}

@Composable
private fun AdminTags(account: AdminAccount, keys: CommandKeyStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<AdminTag>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AdminTag?>(null) }
    var confirmClean by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            rows = account.tags().rows
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "标签读取失败"
        } finally {
            loading = false
        }
    }

    val visible = rows.filter { it.title.contains(filter, true) || (decoded(it.uri) ?: "").contains(filter, true) }

    AdminListPage(
        title = "标签管理",
        onBack = onBack,
        keyword = filter,
        onKeyword = { filter = it },
        keywordHint = "搜索标签",
        loading = loading,
        error = error,
        retry = { reload++ },
        more = false,
        loadingMore = false,
        onLoadMore = {},
        emptyText = "暂无标签",
        count = visible.size,
        actionLabel = "新建",
        onAction = { creating = true },
        secondaryLabel = "清理未使用",
        onSecondary = { confirmClean = true },
    ) {
        items(visible, key = { it.id }) { tag ->
            AdminRowCard(
                title = tag.title,
                subtitle = tag.description?.takeIf(String::isNotBlank) ?: decoded(tag.uri) ?: "无 URI",
                meta = "${decoded(tag.uri) ?: "无 URI"} · 引用 ${tag.referenceCount} · 关注 ${tag.followerCount}",
                badge = "状态 ${tag.status ?: 0}",
                actions = { KitTextAction("编辑", { editing = tag }, compact = true) },
            )
        }
    }

    if (creating) {
        TagDialog(
            tag = null,
            onDismiss = { creating = false },
            onSave = { title, uri, description, icon, statusIndex ->
                val parts = listOf("tag", "create")
                val key = keys.key(parts)
                scope.launch {
                    try {
                        account.createTag(key, title)
                        keys.clear(parts, key)
                        creating = false
                        reload++
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        error = failure.message ?: "新建失败"
                    }
                }
            },
        )
    }

    editing?.let { tag ->
        TagDialog(
            tag = tag,
            onDismiss = { editing = null },
            onSave = { title, uri, description, icon, statusIndex ->
                val parts = listOf("tag", "edit", tag.id)
                val key = keys.key(parts)
                scope.launch {
                    try {
                        account.updateTag(key, tag.id, title, uri, description, icon, statusIndex)
                        keys.clear(parts, key)
                        editing = null
                        reload++
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        error = failure.message ?: "保存失败"
                    }
                }
            },
        )
    }

    if (confirmClean) {
        KitConfirmDialog(
            title = "清理未使用标签",
            text = "将删除没有引用、没有关注者的标签。",
            confirmLabel = "清理",
            onDismissRequest = { confirmClean = false },
            onConfirm = {
                confirmClean = false
                val parts = listOf("tag", "clean")
                val key = keys.key(parts)
                scope.launch {
                    try {
                        account.removeUnusedTags(key)
                        keys.clear(parts, key)
                        reload++
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        error = failure.message ?: "清理失败"
                    }
                }
            },
        )
    }
}

@Composable
private fun AdminDomains(account: AdminAccount, keys: CommandKeyStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<AdminDomain>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AdminDomain?>(null) }
    var confirmDelete by remember { mutableStateOf<AdminDomain?>(null) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            rows = account.domains().rows
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "领域读取失败"
        } finally {
            loading = false
        }
    }

    val visible = rows.filter { it.title.contains(filter, true) || it.uri.contains(filter, true) }

    AdminListPage(
        title = "领域管理",
        onBack = onBack,
        keyword = filter,
        onKeyword = { filter = it },
        keywordHint = "搜索领域",
        loading = loading,
        error = error,
        retry = { reload++ },
        more = false,
        loadingMore = false,
        onLoadMore = {},
        emptyText = "暂无领域",
        count = visible.size,
        actionLabel = "新建",
        onAction = { creating = true },
    ) {
        items(visible, key = { it.id }) { domain ->
            AdminRowCard(
                title = domain.title,
                subtitle = domain.tags.joinToString("、").ifBlank { "无标签" },
                meta = "${decoded(domain.uri) ?: domain.uri} · 标签 ${domain.tagCount} · 导航 ${domain.nav ?: 0}",
                badge = "状态 ${domain.status ?: 0}",
                actions = {
                    KitTextAction("编辑", { editing = domain }, compact = true)
                    KitTextAction("删除", { confirmDelete = domain }, compact = true)
                },
            )
        }
    }

    if (creating) {
        DomainDialog(
            domain = null,
            onDismiss = { creating = false },
            onSave = { title, uri, kind, description, icon, sort, statusIndex, nav ->
                val parts = listOf("domain", "create")
                val key = keys.key(parts)
                scope.launch {
                    try {
                        account.createDomain(key, title, uri, kind, description, icon, "", sort, statusIndex, nav)
                        keys.clear(parts, key)
                        creating = false
                        reload++
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        error = failure.message ?: "新建失败"
                    }
                }
            },
        )
    }

    editing?.let { domain ->
        DomainDialog(
            domain = domain,
            onDismiss = { editing = null },
            onSave = { title, uri, kind, description, icon, sort, statusIndex, nav ->
                val parts = listOf("domain", "edit", domain.id)
                val key = keys.key(parts)
                scope.launch {
                    try {
                        account.updateDomain(key, domain.id, title, uri, kind, description, icon, "", sort, statusIndex, nav)
                        keys.clear(parts, key)
                        editing = null
                        reload++
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        error = failure.message ?: "保存失败"
                    }
                }
            },
        )
    }

    confirmDelete?.let { domain ->
        KitConfirmDialog(
            title = "删除领域",
            text = domain.title,
            confirmLabel = "删除",
            onDismissRequest = { confirmDelete = null },
            onConfirm = {
                confirmDelete = null
                val parts = listOf("domain", "remove", domain.id)
                val key = keys.key(parts)
                scope.launch {
                    try {
                        account.removeDomain(key, domain.id)
                        keys.clear(parts, key)
                        rows = rows.filterNot { it.id == domain.id }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        error = failure.message ?: "删除失败"
                    }
                }
            },
        )
    }
}

@Composable
private fun AdminReservedWords(account: AdminAccount, keys: CommandKeyStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<AdminReservedWord>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var word by remember { mutableStateOf("") }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            rows = account.reservedWords()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "保留词读取失败"
        } finally {
            loading = false
        }
    }

    fun add() {
        val value = word.trim()
        if (value.isEmpty()) return
        val parts = listOf("word", "add", value)
        val key = keys.key(parts)
        scope.launch {
            try {
                account.addReservedWord(key, value)
                keys.clear(parts, key)
                word = ""
                reload++
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "添加失败"
            }
        }
    }

    AdminListPage(
        title = "保留词",
        onBack = onBack,
        keyword = word,
        onKeyword = { word = it },
        keywordHint = "输入要新增的保留词",
        loading = loading,
        error = error,
        retry = { reload++ },
        more = false,
        loadingMore = false,
        onLoadMore = {},
        emptyText = "暂无保留词",
        count = rows.size,
        actionLabel = "添加",
        onAction = ::add,
    ) {
        items(rows, key = { it.id }) { item ->
            AdminRowCard(
                title = item.word,
                subtitle = "注册保留词",
                meta = "",
                actions = {
                    KitTextAction("移除", {
                        val parts = listOf("word", "remove", item.word)
                        val key = keys.key(parts)
                        scope.launch {
                            try {
                                account.removeReservedWord(key, item.word)
                                keys.clear(parts, key)
                                rows = rows.filterNot { it.id == item.id }
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (failure: Exception) {
                                error = failure.message ?: "移除失败"
                            }
                        }
                    }, compact = true)
                },
            )
        }
    }
}

@Composable
private fun AdminArticleDetailDialog(
    article: AdminArticle,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onReindex: () -> Unit,
) {
    KitDialog(
        onDismissRequest = onDismiss,
        title = "帖子详情",
        dismissLabel = "关闭",
        actions = {
            KitTextAction("编辑", onEdit, compact = true)
            KitTextAction("重建索引", onReindex, compact = true)
        },
    ) {
        Column(
            Modifier.heightIn(max = DialogMaxHeight).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            Text(article.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Kit.colors.text)
            Text(
                "${article.authorName} · ${article.statusLabel} · ${article.typeLabel} · ${stamp(article.createdTime)}",
                style = MaterialTheme.typography.labelSmall,
                color = Kit.colors.muted,
            )
            InfoRow("标签", article.tags.ifBlank { "—" })
            InfoRow("列表显示", if (article.showInList == 1) "显示" else "隐藏")
            InfoRow("允许评论", if (article.commentable) "是" else "否")
            InfoRow("打赏积分", article.rewardPoint.toString())
            InfoRow("悬赏积分", article.qnaOfferPoint.toString())
            InfoRow("声明", StatementLabels.getOrElse(article.statement) { "—" })
            if (article.columns.isNotEmpty()) {
                InfoRow("专栏", article.columns.joinToString("、") { it.title.ifBlank { it.id } })
            }
            KitHairline()
            Text(article.content, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
            article.rewardContent?.takeIf(String::isNotBlank)?.let {
                KitHairline()
                Text("打赏内容：$it", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            }
            if (article.recentOperations.isNotEmpty()) {
                Text("最近操作 ${article.recentOperations.size} 条", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted, modifier = Modifier.width(72.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, color = Kit.colors.text)
    }
}

@Composable
private fun AdminArticleEditorPage(
    account: AdminAccount,
    keys: CommandKeyStore,
    articleId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val creating = articleId == null
    var loading by remember { mutableStateOf(!creating) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var authorName by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var statusIndex by remember { mutableIntStateOf(0) }
    var kindIndex by remember { mutableIntStateOf(0) }
    var perfect by remember { mutableStateOf(false) }
    var pushOrder by remember { mutableStateOf("") }
    var showInList by remember { mutableStateOf(true) }
    var commentable by remember { mutableStateOf(true) }
    var rewardPoint by remember { mutableStateOf("0") }
    var qnaOfferPoint by remember { mutableStateOf("0") }
    var statementIndex by remember { mutableIntStateOf(0) }
    var rewardContent by remember { mutableStateOf("") }
    var columnId by remember { mutableStateOf("") }
    var columnTitle by remember { mutableStateOf("") }
    var columnCoverUrl by remember { mutableStateOf("") }
    var chapterNo by remember { mutableStateOf("") }
    var viewCount by remember { mutableStateOf("") }
    var goodCount by remember { mutableStateOf("") }
    var badCount by remember { mutableStateOf("") }
    var collectCount by remember { mutableStateOf("") }
    var watchCount by remember { mutableStateOf("") }

    LaunchedEffect(articleId, attempt) {
        val id = articleId
        if (id == null) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        try {
            val detail = account.articleDetail(id)
            authorName = detail.authorName
            title = detail.title
            content = detail.content
            tags = detail.tags
            statusIndex = (ArticleStatusValues.indexOf(detail.status) - 1)
                .coerceIn(0, ArticleStatusValues.lastIndex - 1)
            kindIndex = ArticleEditorKindValues.indexOf(detail.type).coerceAtLeast(0)
            perfect = detail.perfect == 1
            showInList = detail.showInList == 1
            commentable = detail.commentable
            rewardPoint = detail.rewardPoint.toString()
            qnaOfferPoint = detail.qnaOfferPoint.toString()
            statementIndex = detail.statement.coerceIn(0, 1)
            rewardContent = detail.rewardContent.orEmpty()
            detail.columns.firstOrNull()?.let { column ->
                columnId = column.id
                columnTitle = column.title
                columnCoverUrl = column.coverUrl.orEmpty()
            }
            viewCount = detail.viewCount.toString()
            goodCount = detail.goodCount.toString()
            badCount = detail.badCount.toString()
            collectCount = detail.collectCount.toString()
            watchCount = detail.watchCount.toString()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            loadError = failure.message ?: "帖子详情读取失败"
        } finally {
            loading = false
        }
    }

    fun save() {
        if (saving) return
        val currentId = articleId
        val isCreate = currentId == null
        if (title.isBlank() || content.isBlank()) {
            saveError = "标题和正文不能为空"
            return
        }
        if (isCreate && authorName.isBlank()) {
            saveError = "新增帖子需要作者用户名"
            return
        }
        val payload = JSONObject()
        payload.put("title", title.trim())
        payload.put("content", content)
        payload.put("kind", ArticleEditorKindValues[kindIndex])
        payload.put("tags", tags.trim())
        payload.put("statement", statementIndex)
        payload.put("showInList", if (showInList) 1 else 0)
        payload.put("commentable", if (commentable) 1 else 0)
        payload.put("rewardPoint", rewardPoint.trim().ifBlank { "0" })
        payload.put("qnaOfferPoint", qnaOfferPoint.trim().ifBlank { "0" })
        if (isCreate) payload.put("userName", authorName.trim())
        if (rewardContent.isNotBlank()) payload.put("rewardContent", rewardContent)
        if (pushOrder.isNotBlank()) payload.put("pushOrder", pushOrder.trim())
        if (columnId.isNotBlank()) payload.put("columnId", columnId.trim())
        if (columnTitle.isNotBlank()) payload.put("columnTitle", columnTitle.trim())
        if (columnCoverUrl.isNotBlank()) payload.put("columnCoverUrl", columnCoverUrl.trim())
        if (chapterNo.isNotBlank()) payload.put("chapterNo", chapterNo.trim())
        if (!isCreate) {
            payload.put("status", ArticleStatusValues.drop(1)[statusIndex])
            payload.put("perfect", if (perfect) 1 else 0)
            listOf(
                "viewCount" to viewCount,
                "goodCount" to goodCount,
                "badCount" to badCount,
                "collectCount" to collectCount,
                "watchCount" to watchCount,
            ).forEach { (name, text) ->
                text.trim().toLongOrNull()?.let { payload.put(name, it) }
            }
        }
        val parts = if (isCreate) listOf("article", "add") else listOf("article", "edit", currentId.orEmpty())
        val key = keys.key(parts)
        saving = true
        saveError = null
        scope.launch {
            try {
                if (isCreate) {
                    account.articleAdd(key, payload.toString())
                } else {
                    account.articleEdit(key, currentId.orEmpty(), payload.toString())
                }
                keys.clear(parts, key)
                saving = false
                onSaved()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                saveError = failure.message ?: "保存失败"
                saving = false
            }
        }
    }

    val canSave = !saving && title.isNotBlank() && content.isNotBlank() &&
        (!creating || authorName.isNotBlank())
    BackHandler(enabled = !saving) { onBack() }
    Column(Modifier.fillMaxSize().background(Kit.pageBackground).statusBarsPadding()) {
        KitTopBar(
            if (creating) "新增帖子" else "编辑帖子",
            onBack = { if (!saving) onBack() },
            actions = {
                KitTextAction(
                    if (saving) "保存中…" else "保存",
                    ::save,
                    enabled = canSave,
                    compact = true,
                )
            },
        )
        when {
            loading -> Column(Modifier.fillMaxWidth().padding(Kit.sizes.page)) {
                KitInlineLoading("正在读取帖子…")
            }
            loadError != null -> Column(
                Modifier.fillMaxWidth().padding(Kit.sizes.page),
                verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
            ) {
                Text("没有读到帖子内容", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Kit.colors.text)
                Text(loadError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                KitTextAction("重试", { attempt++ }, compact = true)
                KitTextAction("返回", onBack, compact = true)
            }
            else -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = Kit.sizes.page)
                    .padding(top = KitSpacing.md, bottom = KitSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(KitSpacing.xl),
            ) {
                PrefSection(if (creating) "新帖" else "正文") {
                    if (creating) {
                        KitTextField(
                            authorName,
                            { authorName = it },
                            label = "作者用户名",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        InfoRow("作者", authorName.ifBlank { "—" })
                    }
                    KitTextField(title, { title = it }, label = "标题", modifier = Modifier.fillMaxWidth())
                    KitTextField(
                        content,
                        { content = it },
                        label = "正文（Markdown）",
                        singleLine = false,
                        minLines = 12,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                PrefSection("发布设置") {
                    if (!creating) {
                        EditorChoiceRow("状态", ArticleStatusLabels.drop(1), statusIndex) { statusIndex = it }
                    }
                    EditorChoiceRow("类型", ArticleEditorKindLabels, kindIndex) { kindIndex = it }
                    if (!creating) KitCheckRow(perfect, { perfect = it }, "精选")
                    KitCheckRow(showInList, { showInList = it }, "显示在列表")
                    KitCheckRow(commentable, { commentable = it }, "允许评论")
                    KitTextField(tags, { tags = it }, label = "标签（逗号分隔）", modifier = Modifier.fillMaxWidth())
                    EditorChoiceRow("声明", StatementLabels, statementIndex) { statementIndex = it }
                    if (!creating) {
                        KitTextField(
                            pushOrder,
                            { pushOrder = it.filter { c -> c.isDigit() || c == '-' }.take(12) },
                            label = "推送排序（可空）",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                PrefSection("打赏与悬赏") {
                    KitTextField(
                        rewardPoint,
                        { rewardPoint = it.filter(Char::isDigit).take(9) },
                        label = "打赏积分",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    KitTextField(
                        qnaOfferPoint,
                        { qnaOfferPoint = it.filter(Char::isDigit).take(9) },
                        label = "悬赏积分（问答）",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    KitTextField(
                        rewardContent,
                        { rewardContent = it },
                        label = "打赏内容（可空）",
                        singleLine = false,
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                PrefSection("专栏章节") {
                    KitTextField(columnId, { columnId = it }, label = "专栏 ID（可空）", modifier = Modifier.fillMaxWidth())
                    KitTextField(columnTitle, { columnTitle = it }, label = "专栏标题（可空）", modifier = Modifier.fillMaxWidth())
                    KitTextField(columnCoverUrl, { columnCoverUrl = it }, label = "专栏封面 URL（可空）", modifier = Modifier.fillMaxWidth())
                    KitTextField(
                        chapterNo,
                        { chapterNo = it.filter(Char::isDigit).take(6) },
                        label = "章节号 1-100000（可空）",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (!creating) {
                    PrefSection("计数修正") {
                        CountField("浏览量", viewCount) { viewCount = it }
                        CountField("点赞数", goodCount) { goodCount = it }
                        CountField("点踩数", badCount) { badCount = it }
                        CountField("收藏数", collectCount) { collectCount = it }
                        CountField("观看数", watchCount) { watchCount = it }
                    }
                }
                Text(
                    if (creating) {
                        "留空的可选字段按服务端默认值处理；计数与状态由服务端决定。"
                    } else {
                        "留空的字段不会改动；置顶值不通过这里修改。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
                saveError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                KitButton(
                    if (saving) "保存中…" else "保存",
                    ::save,
                    Modifier.fillMaxWidth(),
                    canSave,
                )
            }
        }
    }
}

@Composable
private fun EditorChoiceRow(label: String, options: List<String>, index: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = KitSpacing.touch), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
        Spacer(Modifier.weight(1f))
        StatusMenu(options, index, onSelect)
    }
}

@Composable
private fun CountField(label: String, value: String, onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = KitSpacing.touch), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text, modifier = Modifier.weight(1f))
        KitTextField(
            value,
            { onChange(it.filter(Char::isDigit).take(9)) },
            modifier = Modifier.width(120.dp),
            placeholder = "不改",
        )
    }
}

@Composable
private fun CommentEditDialog(comment: AdminComment, onDismiss: () -> Unit, onSave: (Int, Int) -> Unit) {
    var status by remember { mutableIntStateOf(if (comment.status == 1) 2 else 1) }
    var visible by remember { mutableIntStateOf(if (comment.visible == 1) 1 else 0) }

    KitDialog(
        onDismissRequest = onDismiss,
        title = "编辑评论",
        confirmLabel = "保存",
        onConfirm = { onSave(status, visible) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("状态", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
            Spacer(Modifier.width(KitSpacing.sm))
            StatusMenu(ModerationLabels.drop(1), status - 1, { status = it + 1 })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("可见性", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
            Spacer(Modifier.width(KitSpacing.sm))
            StatusMenu(listOf("所有人", "仅作者"), visible, { visible = it })
        }
    }
}

@Composable
private fun BreezemoonEditDialog(moon: AdminBreezemoon, onDismiss: () -> Unit, onSave: (String, Int) -> Unit) {
    var content by remember { mutableStateOf(moon.content) }
    var status by remember { mutableIntStateOf(if (moon.status == 1) 2 else 1) }

    KitDialog(
        onDismissRequest = onDismiss,
        title = "编辑清风明月",
        confirmLabel = "保存",
        onConfirm = { onSave(content, status) },
    ) {
        KitTextField(content, { content = it }, label = "内容", singleLine = false, minLines = 4)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("状态", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
            Spacer(Modifier.width(KitSpacing.sm))
            StatusMenu(ModerationLabels.drop(1), status - 1, { status = it + 1 })
        }
    }
}

@Composable
private fun MilestoneEditDialog(
    milestone: AdminMilestone,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, Int) -> Unit,
) {
    var title by remember { mutableStateOf(milestone.title) }
    var content by remember { mutableStateOf(milestone.content) }
    var link by remember { mutableStateOf(milestone.link ?: "") }
    var date by remember { mutableStateOf(if (milestone.date > 0) stamp(milestone.date) else "") }
    var endDate by remember { mutableStateOf(milestone.endDate?.takeIf { it > 0 }?.let(::stamp) ?: "") }
    var status by remember { mutableIntStateOf(0) }

    KitDialog(
        onDismissRequest = onDismiss,
        title = "编辑大事记",
        confirmLabel = "保存",
        onConfirm = { onSave(title, content, link, date, endDate, status) },
    ) {
        Column(Modifier.heightIn(max = DialogMaxHeight).verticalScroll(rememberScrollState())) {
            KitTextField(title, { title = it }, label = "标题")
            KitTextField(content, { content = it }, label = "内容", singleLine = false, minLines = 4)
            KitTextField(link, { link = it }, label = "链接")
            KitTextField(date, { date = it }, label = "开始日期 (yyyy-MM-dd HH:mm)")
            KitTextField(endDate, { endDate = it }, label = "结束日期")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("状态", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                Spacer(Modifier.width(KitSpacing.sm))
                StatusMenu(MilestoneStatusLabels, status, { status = it })
            }
        }
    }
}

@Composable
private fun RepeaterAddDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var kind by remember { mutableIntStateOf(0) }
    var content by remember { mutableStateOf("") }

    KitDialog(
        onDismissRequest = onDismiss,
        title = "添加复读内容",
        confirmLabel = "添加",
        onConfirm = { onSave(RepeaterKinds[kind], content) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("种类", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
            Spacer(Modifier.width(KitSpacing.sm))
            StatusMenu(RepeaterKindLabels, kind, { kind = it })
        }
        KitTextField(content, { content = it }, label = "内容", singleLine = false, minLines = 3)
    }
}

@Composable
private fun TagDialog(
    tag: AdminTag?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Int) -> Unit,
) {
    var title by remember { mutableStateOf(tag?.title ?: "") }
    var uri by remember { mutableStateOf(tag?.uri ?: "") }
    var description by remember { mutableStateOf(tag?.description ?: "") }
    var icon by remember { mutableStateOf(tag?.icon ?: "") }
    var status by remember { mutableIntStateOf(tag?.status?.coerceIn(0, 1) ?: 1) }

    KitDialog(
        onDismissRequest = onDismiss,
        title = if (tag == null) "新建标签" else "编辑标签",
        confirmLabel = if (tag == null) "新建" else "保存",
        onConfirm = { onSave(title, uri, description, icon, status) },
    ) {
        Column(Modifier.heightIn(max = DialogMaxHeight).verticalScroll(rememberScrollState())) {
            KitTextField(title, { title = it }, label = "标题")
            KitTextField(uri, { uri = it }, label = "URI")
            KitTextField(description, { description = it }, label = "描述", singleLine = false, minLines = 2)
            KitTextField(icon, { icon = it }, label = "图标路径")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("状态", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                Spacer(Modifier.width(KitSpacing.sm))
                StatusMenu(listOf("正常", "停用"), status, { status = it })
            }
        }
    }
}

@Composable
private fun DomainDialog(
    domain: AdminDomain?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, Int, Int, Int) -> Unit,
) {
    var title by remember { mutableStateOf(domain?.title ?: "") }
    var uri by remember { mutableStateOf(domain?.uri ?: "") }
    var kind by remember { mutableStateOf(domain?.type ?: "") }
    var description by remember { mutableStateOf(domain?.description ?: "") }
    var icon by remember { mutableStateOf(domain?.icon ?: "") }
    var sort by remember { mutableStateOf(domain?.sort?.toString() ?: "") }
    var status by remember { mutableIntStateOf(domain?.status?.coerceIn(0, 1) ?: 1) }
    var nav by remember { mutableIntStateOf(domain?.nav?.coerceIn(0, 1) ?: 0) }

    KitDialog(
        onDismissRequest = onDismiss,
        title = if (domain == null) "新建领域" else "编辑领域",
        confirmLabel = if (domain == null) "新建" else "保存",
        onConfirm = {
            onSave(title, uri, kind, description, icon, sort.toIntOrNull() ?: 0, status, nav)
        },
    ) {
        Column(Modifier.heightIn(max = DialogMaxHeight).verticalScroll(rememberScrollState())) {
            KitTextField(title, { title = it }, label = "标题")
            KitTextField(uri, { uri = it }, label = "URI")
            KitTextField(kind, { kind = it }, label = "类型")
            KitTextField(description, { description = it }, label = "描述", singleLine = false, minLines = 2)
            KitTextField(icon, { icon = it }, label = "图标路径")
            KitTextField(sort, { sort = it }, label = "排序")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("状态", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                Spacer(Modifier.width(KitSpacing.sm))
                StatusMenu(listOf("正常", "停用"), status, { status = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("导航", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                Spacer(Modifier.width(KitSpacing.sm))
                StatusMenu(listOf("不显示", "显示"), nav, { nav = it })
            }
        }
    }
}





