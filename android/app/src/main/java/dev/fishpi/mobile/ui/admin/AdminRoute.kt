package dev.fishpi.mobile.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import dev.fishpi.mobile.ui.kit.KitDialog
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.fishpi.mobile.data.AdminAccount
import dev.fishpi.mobile.data.AdminCapabilities
import dev.fishpi.mobile.data.AdminDashboard
import dev.fishpi.mobile.data.AdminReport
import dev.fishpi.mobile.domain.command.CommandKeyStore
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitActionRow
import dev.fishpi.mobile.ui.kit.KitBadge
import dev.fishpi.mobile.ui.kit.KitButton
import dev.fishpi.mobile.ui.kit.KitConfirmDialog
import dev.fishpi.mobile.ui.kit.KitDropdownItem
import dev.fishpi.mobile.ui.kit.KitDropdownMenu
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitErrorCard
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitInlineLoading
import dev.fishpi.mobile.ui.kit.KitPageCrossfade
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTabRow
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.overlay.LocalMediaOverlay
import dev.fishpi.mobile.ui.overlay.rememberImagePreview
import dev.fishpi.mobile.ui.preferences.PrefSection
import dev.fishpi.mobile.utils.MarkdownMediaType
import dev.fishpi.mobile.utils.extractImageTokens
import dev.fishpi.mobile.utils.toPlainMessageText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val StatusLabels = listOf("待处理", "全部", "已处理", "已忽略")
private val StatusValues = listOf("pending", "all", "handled", "ignored")
private val TypeLabels = listOf("全部", "帖子", "评论", "会员", "聊天室", "复读")
private val TypeValues = listOf(-1, 0, 1, 2, 3, 4)

@Composable
internal fun AdminRoute(handle: Long, onBack: () -> Unit) {
    val account = remember(handle) { AdminAccount(handle) }
    val context = LocalContext.current
    val keys = remember(handle) { CommandKeyStore(context, handle, "admin-command-keys") }
    var screen by remember(handle) { mutableStateOf("home") }
    var section by remember(handle) { mutableStateOf(AdminSections.first().key) }
    var capabilities by remember(handle) { mutableStateOf<AdminCapabilities?>(null) }
    var dashboard by remember(handle) { mutableStateOf<AdminDashboard?>(null) }
    var loading by remember(handle) { mutableStateOf(true) }
    var error by remember(handle) { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(handle, reload) {
        loading = true
        error = null
        try {
            capabilities = account.capabilities()
            dashboard = account.dashboard()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "管理数据读取失败"
        } finally {
            loading = false
        }
    }

    val warning by keys.warning.collectAsState()
    warning?.let { message ->
        KitDialog(onDismissRequest = { keys.warning.value = null }, title = "已收到服务端回执", dismissLabel = "知道了") {
            Text(message, color = Kit.colors.warm)
        }
    }
    when (screen) {
        "reports" -> {
            BackHandler { screen = "home" }
            AdminReports(account, keys, { screen = "home" }) { reload++ }
        }
        "content" -> {
            BackHandler { screen = "home" }
            AdminContentRoute(account, keys, section, { screen = "home" })
        }
        "ips" -> {
            BackHandler { screen = "home" }
            AdminIps(account, keys, { screen = "home" })
        }
        else -> {
            BackHandler(onBack = onBack)
            AdminHome(capabilities, dashboard, loading, error, { reload++ }, onBack, { screen = "reports" }, { screen = "ips" }) {
                section = it
                screen = "content"
            }
        }
    }
}

@Composable
private fun AdminHome(
    capabilities: AdminCapabilities?,
    dashboard: AdminDashboard?,
    loading: Boolean,
    error: String?,
    retry: () -> Unit,
    onBack: () -> Unit,
    openReports: () -> Unit,
    openIps: () -> Unit,
    openContent: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        KitTopBar("管理后台", onBack = onBack, actions = {
            KitIconAction(KitIcons.Refresh, "刷新", retry, enabled = !loading)
        })
        KitPageCrossfade(loading && dashboard == null && error == null, "正在读取管理数据") {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(Kit.sizes.page),
                verticalArrangement = Arrangement.spacedBy(KitSpacing.lg),
            ) {
                error?.let { message ->
                    item(key = "error") { KitErrorCard("管理数据读取失败", message, onRetry = retry) }
                }
                dashboard?.let { data ->
                    item(key = "overview") {
                        PrefSection("概览") {
                            Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xl)) {
                                StatBlock(data.pendingReports?.toString() ?: "—", "待处理举报")
                                StatBlock(data.pendingIdentityApplications?.toString() ?: "—", "待审实名")
                            }
                            data.communityStats?.let { stats ->
                                Text(
                                    "成员 ${stats.memberCount} · 帖子 ${stats.articleCount} · 评论 ${stats.commentCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Kit.colors.muted,
                                )
                            }
                        }
                    }
                }
                item(key = "tools") {
                    PrefSection("工具") {
                        KitActionRow(KitIcons.Inbox, "举报中心", "处理与忽略用户举报", openReports)
                        KitActionRow(KitIcons.WarningAmber, "IP 防火墙", "临时开关、批量封禁与解封", openIps, showDivider = false)
                    }
                }
                item(key = "content") {
                    PrefSection("内容治理") {
                        AdminSections.forEachIndexed { index, it ->
                            KitActionRow(it.icon, it.title, it.detail, { openContent(it.key) }, showDivider = index != AdminSections.lastIndex)
                        }
                    }
                }
                item(key = "permissions") {
                    PrefSection("我的权限") {
                        val data = capabilities
                        if (data == null) {
                            Text("未能读取权限", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
                        } else {
                            Text(
                                data.roleName.ifBlank { "无角色" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Kit.colors.text,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                                if (data.isAdmin) KitBadge("管理员")
                                if (data.isSecurityOperator) KitBadge("安全运营")
                                if (data.isIdentityReviewer) KitBadge("实名审核")
                            }
                            Text(
                                "可进入后台：${if (data.canEnterConsole) "是" else "否"} · 权限项 ${data.permissions.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Kit.colors.muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBlock(value: String, label: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.text)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted, maxLines = 1)
    }
}

@Composable
private fun AdminReports(
    account: AdminAccount,
    keys: CommandKeyStore,
    onBack: () -> Unit,
    onCompleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var status by rememberSaveable { mutableIntStateOf(0) }
    var type by rememberSaveable { mutableIntStateOf(0) }
    var typeOpen by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf<List<AdminReport>>(emptyList()) }
    var page by remember { mutableStateOf(1L) }
    var more by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Pair<AdminReport, Boolean>?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(status, type, reload) {
        loading = true
        error = null
        try {
            val result = account.reports(StatusValues[status], TypeValues[type], 1)
            rows = result.rows
            page = result.page
            more = result.more
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "举报读取失败"
        } finally {
            loading = false
        }
    }

    fun loadMore() {
        if (loadingMore || !more) return
        loadingMore = true
        scope.launch {
            try {
                val result = account.reports(StatusValues[status], TypeValues[type], (page + 1).toInt())
                rows = rows + result.rows
                page = result.page
                more = result.more
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "举报读取失败"
            } finally {
                loadingMore = false
            }
        }
    }

    fun resolve(report: AdminReport, handled: Boolean) {
        val action = if (handled) "handle" else "ignore"
        val parts = listOf("report", action, report.id)
        scope.launch {
            try {
                val key = keys.key(parts)
                if (handled) account.reportHandle(key, report.id) else account.reportIgnore(key, report.id)
                keys.clear(parts, key)
                rows = rows.map { if (it.id == report.id) it.copy(handled = if (handled) 1 else 2) else it }
                onCompleted()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "操作失败"
            }
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        KitTopBar("举报中心", onBack = onBack, actions = {
            KitIconAction(KitIcons.Refresh, "刷新", { reload++ }, enabled = !loading)
        })
        KitTabRow(StatusLabels, status, onSelect = { status = it })
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                KitTextAction("目标：${TypeLabels[type]}", { typeOpen = true }, compact = true)
                KitDropdownMenu(typeOpen, { typeOpen = false }) {
                    TypeLabels.forEachIndexed { index, label ->
                        KitDropdownItem(label, onClick = {
                            type = index
                            typeOpen = false
                        })
                    }
                }
            }
            Spacer(Modifier.width(KitSpacing.sm))
            Text(
                "共 ${rows.size} 条",
                style = MaterialTheme.typography.labelSmall,
                color = Kit.colors.muted,
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            KitPageCrossfade(loading, "正在读取举报") {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = Kit.sizes.page,
                        end = Kit.sizes.page,
                        bottom = KitSpacing.xl,
                    ),
                ) {
                    error?.let { message ->
                        item(key = "error") { KitErrorCard("举报读取失败", message, onRetry = { reload++ }) }
                    }
                    if (rows.isEmpty() && error == null) {
                        item(key = "empty") {
                            KitEmpty("暂无举报", if (status == 0) "当前没有待处理举报" else null)
                        }
                    }
                    items(rows, key = { it.id }) { report ->
                        ReportItem(report) { handled -> confirm = report to handled }
                    }
                    if (more) {
                        item(key = "more") {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                if (loadingMore) {
                                    KitInlineLoading("正在加载")
                                } else {
                                    KitButton("加载更多", ::loadMore, prominent = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirm?.let { (report, handled) ->
        KitConfirmDialog(
            title = if (handled) "标记为已处理" else "忽略这条举报",
            text = "${report.targetTypeLabel} · ${report.reasonLabel}",
            confirmLabel = if (handled) "处理" else "忽略",
            onDismissRequest = { confirm = null },
            onConfirm = {
                confirm = null
                resolve(report, handled)
            },
        )
    }
}

@Composable
private fun ReportItem(report: AdminReport, onResolve: (Boolean) -> Unit) {
    val images = remember(report.target.title, report.target.snippet) {
        (report.target.title.orEmpty() + "\n" + report.target.snippet.orEmpty())
            .extractImageTokens()
            .filter { it.type == MarkdownMediaType.Image }
            .map { it.url }
            .distinct()
    }
    val media = LocalMediaOverlay.current
    Column(
        Modifier.fillMaxWidth().padding(vertical = KitSpacing.md),
        verticalArrangement = Arrangement.spacedBy(KitSpacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                report.reporterNickname?.takeIf(String::isNotBlank) ?: report.reporterName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Kit.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            KitBadge(
                when (report.handled) {
                    1 -> "已处理"
                    2 -> "已忽略"
                    else -> "待处理"
                },
            )
        }
        Text(
            "${report.targetTypeLabel} · ${report.reasonLabel}",
            style = MaterialTheme.typography.labelSmall,
            color = Kit.colors.muted,
        )
        report.target.title?.toPlainMessageText()?.takeIf(String::isNotBlank)?.let { title ->
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = Kit.colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        report.target.snippet?.toPlainMessageText()?.takeIf(String::isNotBlank)?.let { snippet ->
            Text(
                snippet,
                style = MaterialTheme.typography.bodySmall,
                color = Kit.colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (images.isNotEmpty()) {
            val loader = rememberFishPiImageLoader()
            Row(
                Modifier.fillMaxWidth().padding(top = KitSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                images.take(4).forEachIndexed { index, url ->
                    val preview = rememberImagePreview(url)
                    Box(
                        Modifier.size(72.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Kit.colors.raised)
                            .clickable { media.open(images, index, preview.frame()) },
                    ) {
                        AsyncImage(
                            model = url,
                            onSuccess = preview::loaded,
                            imageLoader = loader,
                            contentDescription = "举报内容图片 ${index + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                if (images.size > 4) {
                    Text(
                        "+${images.size - 4}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Kit.colors.muted,
                    )
                }
            }
        }
        report.memo.takeIf(String::isNotBlank)?.let { memo ->
            Text(
                "举报说明：$memo",
                style = MaterialTheme.typography.bodySmall,
                color = Kit.colors.text,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                clock(report.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = Kit.colors.muted,
                modifier = Modifier.weight(1f),
            )
            if (report.handled == 0) {
                KitTextAction("忽略", { onResolve(false) }, compact = true)
                Spacer(Modifier.width(KitSpacing.sm))
                KitTextAction("处理", { onResolve(true) }, compact = true)
            }
        }
    }
    KitHairline(Modifier.fillMaxWidth())
}

private fun clock(millis: Long): String {
    if (millis <= 0) return ""
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
}
