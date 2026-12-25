package dev.fishpi.mobile.ui.milestone

import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitPageColumn

import android.text.Html
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.shared.content.safeWebSource
import dev.fishpi.mobile.compat.feed.FeedImage
import dev.fishpi.mobile.compat.feed.FeedRichContent
import dev.fishpi.mobile.compat.feed.rememberFeedMediaPicker
import dev.fishpi.mobile.data.MilestoneEvent
import dev.fishpi.mobile.data.MilestoneMedia
import dev.fishpi.mobile.data.MilestoneSubmission
import dev.fishpi.mobile.domain.milestone.MilestoneComposeState
import dev.fishpi.mobile.domain.milestone.MilestoneController
import dev.fishpi.mobile.domain.milestone.MilestoneScreen
import dev.fishpi.mobile.domain.milestone.MilestoneSubmissionsState
import dev.fishpi.mobile.domain.milestone.MilestoneTimelineState
import dev.fishpi.mobile.ui.bottomBarContentPadding
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitBadge
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitButton
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitChip
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitIconTile
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitRadius
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitTextField
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.nav.RouteBackEffect
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun MilestoneRoute(handle: Long, account: String, onBack: () -> Unit, onOpenUser: (String) -> Unit) {
    val context = LocalContext.current
    val controller = remember(handle, account) { MilestoneController(context, handle, account) }
    DisposableEffect(controller) { onDispose { controller.close() } }
    val screen by controller.screen.collectAsStateWithLifecycle()
    val timeline by controller.timeline.collectAsStateWithLifecycle()
    val compose by controller.compose.collectAsStateWithLifecycle()
    val submissions by controller.submissions.collectAsStateWithLifecycle()
    when (screen) {
        MilestoneScreen.Timeline -> TimelineScreen(
            state = timeline,
            onBack = onBack,
            onRefresh = controller::refresh,
            onOlder = controller::older,
            onCompose = controller::openCompose,
            onSubmissions = controller::openSubmissions,
            onOpenUser = onOpenUser,
        )

        MilestoneScreen.Compose -> ComposeScreen(controller = controller, state = compose, onBack = controller::closeCompose)

        MilestoneScreen.Submissions -> SubmissionsScreen(
            controller = controller,
            state = submissions,
            onBack = controller::openTimeline,
        )
    }
}

@Composable
private fun TimelineScreen(
    state: MilestoneTimelineState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOlder: () -> Unit,
    onCompose: () -> Unit,
    onSubmissions: () -> Unit,
    onOpenUser: (String) -> Unit,
) {
    KitPageColumn {
        KitTopBar(
            title = "社区大事记",
            onBack = onBack,
            actions = {
                KitIconAction(KitIcons.Refresh, "刷新大事记", onRefresh)
                KitIconAction(KitIcons.Edit, "投稿大事记", onCompose)
                KitIconAction(KitIcons.CheckCircle, "我的投稿", onSubmissions)
            },
        )
        Box(Modifier.weight(1f)) {
            when {
                state.loading && state.events.isEmpty() -> KitSkeletonList(rows = 3)

                state.error != null && state.events.isEmpty() -> KitEmpty(
                    title = "暂时无法加载大事记",
                    detail = state.error,
                    actionLabel = "重试",
                    onAction = onRefresh,
                )

                state.events.isEmpty() -> KitEmpty(title = "还没有大事记", detail = "等第一条社区大事记出现")
                else -> TimelineList(state, onOlder, onOpenUser)
            }
        }
    }
}

@Composable
private fun TimelineList(state: MilestoneTimelineState, onOlder: () -> Unit, onOpenUser: (String) -> Unit) {
    val entries = remember(state.events) { timelineEntries(state.events) }
    val listState = rememberLazyListState()
    PagingTrigger(listState, onOlder)
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    val viewer = LocalUriHandler.current
    val open: (String) -> Unit = { raw ->
        safeWebSource(raw)?.let { url -> runCatching { viewer.openUri(url) } }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Kit.sizes.page,
            end = Kit.sizes.page,
            top = Kit.sizes.page,
            bottom = Kit.sizes.page + bottomBarContentPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(KitSpacing.md),
    ) {
        item(key = "intro") {
            Text(
                "按时间回看社区里值得记住的节点。",
                style = MaterialTheme.typography.bodyMedium,
                color = Kit.colors.muted,
            )
        }
        items(entries, key = { it.key }) { entry ->
            when (entry) {
                is TimelineEntry.Year -> GroupHeader(title = "${entry.year} 年", small = false)
                is TimelineEntry.Month -> GroupHeader(title = "${entry.month.toIntOrNull() ?: entry.month} 月", small = true)
                is TimelineEntry.Event -> {
                    val event = entry.event
                    TimelineCard(
                        event = event,
                        expanded = expanded[event.id] == true,
                        onToggle = { expanded[event.id] = expanded[event.id] != true },
                        onOpen = open,
                        onOpenUser = onOpenUser,
                    )
                }
            }
        }
        item(key = "paging") {
            PagingFooter(
                loadingOlder = state.loadingOlder,
                olderError = state.olderError,
                hasMore = state.hasMore,
                emptyLabel = "没有更早的大事记了",
                onLoadOlder = onOlder,
            )
        }
    }
}

@Composable
private fun GroupHeader(title: String, small: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = if (small) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
            fontWeight = if (small) FontWeight.Medium else FontWeight.Bold,
            color = if (small) Kit.colors.muted else Kit.colors.text,
        )
        Spacer(Modifier.width(KitSpacing.md))
        KitHairline(Modifier.weight(1f))
    }
}

@Composable
private fun TimelineCard(
    event: MilestoneEvent,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenUser: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        TimelineRail()
        Spacer(Modifier.width(KitSpacing.md))
        val card: @Composable ColumnScope.() -> Unit = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                Text(
                    event.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Kit.colors.text,
                )
                Text(dateLabel(event), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                event.media?.let { media ->
                    MediaPreview(media = media, title = event.title, onOpen = onOpen)
                }
                val body = remember(event.id, event.content, event.contentHtml) { plainText(event) }
                if (body.isNotBlank() && !expanded) {
                    Text(
                        body.take(180),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kit.colors.muted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (expanded) {
                    FeedRichContent(event.contentHtml, onOpenUser)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (body.length > 180 || event.contentHtml.isNotBlank()) {
                        KitTextAction(if (expanded) "收起" else "展开全文", onToggle, compact = true)
                    }
                    Spacer(Modifier.weight(1f))
                    val link = event.link
                    if (link.isNotBlank() && safeWebSource(link) != null) {
                        KitTextAction("相关链接", { onOpen(link) }, compact = true)
                    }
                }
            }
        }
        Column(Modifier.weight(1f)) { card() }
    }
}

@Composable
private fun TimelineRail() {
    val outline = Kit.colors.outline
    val accent = Kit.colors.accent
    val background = Kit.colors.bg
    Box(Modifier.width(24.dp).fillMaxHeight()) {
        Canvas(Modifier.fillMaxSize()) {
            val x = 12.dp.toPx()
            drawLine(
                color = outline,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx())),
            )
            val dot = Offset(x, 14.dp.toPx())
            drawCircle(background, radius = 6.dp.toPx(), center = dot)
            drawCircle(accent, radius = 4.dp.toPx(), center = dot)
        }
    }
}

@Composable
private fun MediaPreview(media: MilestoneMedia, title: String, onOpen: (String) -> Unit) {
    if (media.kind == "video") {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(KitRadius.control))
                .background(Kit.colors.soft)
                .clickable { onOpen(media.url) }
                .padding(KitSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
        ) {
            KitIconTile(KitIcons.Link, Kit.colors.accent, size = 36.dp, flat = true)
            Column(Modifier.weight(1f)) {
                Text("视频", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
                Text(
                    media.caption.ifBlank { "点击查看" },
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        FeedImage(
            model = media.url,
            description = media.caption.ifBlank { title },
            modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(KitRadius.control)),
            scale = ContentScale.Crop,
        )
    }
}

@Composable
private fun ComposeScreen(controller: MilestoneController, state: MilestoneComposeState, onBack: () -> Unit) {
    val focus = LocalFocusManager.current
    val picker = rememberFeedMediaPicker(
        onPicked = { uri, video -> focus.clearFocus(); controller.attach(uri, video) },
        onError = controller::pickerFailed,
    )
    var confirmExit by remember { mutableStateOf(false) }
    val dirty = state.title.isNotBlank() || state.date.isNotBlank() || state.text.isNotBlank() ||
        state.link.isNotBlank() || state.uploadId != null || state.caption.isNotBlank() ||
        state.endDate.isNotBlank()
    val leave: () -> Unit = {
        when {
            state.submitting -> Unit
            dirty && !state.submitted && !state.unknown -> confirmExit = true
            else -> onBack()
        }
    }
    RouteBackEffect(enabled = dirty, onBack = leave)
    KitPageColumn {
        KitTopBar(title = "投稿大事记", onBack = leave)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(Kit.sizes.page),
            verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
        ) {
            KitTextField(
                value = state.title,
                onValueChange = controller::setTitle,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = "标题",
                enabled = !state.submitting && !state.submitted && !state.unknown,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                KitTextField(
                    value = state.date,
                    onValueChange = controller::setDate,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = "发生日期",
                    placeholder = "YYYY-MM-DD",
                    enabled = !state.submitting && !state.submitted && !state.unknown,
                )
                KitTextField(
                    value = state.endDate,
                    onValueChange = controller::setEndDate,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = "结束日期",
                    placeholder = "可选",
                    enabled = !state.submitting && !state.submitted && !state.unknown,
                )
            }
            KitTextField(
                value = state.text,
                onValueChange = controller::setText,
                modifier = Modifier.fillMaxWidth(),
                minLines = 8,
                label = "正文（支持 Markdown）",
                enabled = !state.submitting && !state.submitted && !state.unknown,
            )
            KitTextField(
                value = state.link,
                onValueChange = controller::setLink,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = "相关链接（可选）",
                placeholder = "/article/… 或 https://…",
                enabled = !state.submitting && !state.submitted && !state.unknown,
            )
            AttachmentEditor(controller, state, picker)
            state.error?.let { message ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
            when {
                state.unknown -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    Text("投稿结果尚未确认", style = MaterialTheme.typography.titleSmall, color = Kit.colors.text)
                    Text(
                        "请先在我的投稿核对。使用原请求重试会取回原回执；若此前未送达，将实际提交审核。" +
                            state.uploadedUrl?.let { "\n附件：$it\n说明：${state.caption}" }.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Kit.colors.muted,
                    )
                    if (!state.checking) {
                        KitTextAction("查看我的投稿", controller::openSubmissions, compact = true)
                        KitTextAction(if (state.reviewKey == null) "重新读取记录" else "确认按原请求重试", controller::checkUnknown, compact = true)
                        state.reviewKey?.let { key ->
                            var stop by remember(key) { mutableStateOf(false) }
                            KitTextAction("结束核对", { stop = true }, compact = true)
                            if (stop) KitDialog(onDismissRequest = { stop = false }, title = "已人工核对投稿？", confirmLabel = "结束核对",
                                onConfirm = { stop = false; controller.stopTracking(key) }) {
                                Text("${state.title} · ${state.date}\n将删除本机投稿快照，不撤销或确认服务器操作。再次投稿可能重复。")
                            }
                        }
                    } else Text("正在核对投稿…")
                }

                state.submitted -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    Text("投稿已提交", style = MaterialTheme.typography.titleSmall, color = Kit.colors.success)
                    Text(
                        "审核通过后会出现在大事记中，可在「我的投稿」查看进度。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Kit.colors.muted,
                    )
                }

                else -> KitButton(
                    label = if (state.submitting) "正在提交…" else "提交审核",
                    onClick = controller::askSubmit,
                    enabled = state.canSubmit,
                )
            }
        }
    }
    if (confirmExit) {
        KitDialog(
            onDismissRequest = { confirmExit = false },
            title = "放弃这次投稿？",
            actions = {
                KitTextAction("继续填写", { confirmExit = false }, compact = true)
                KitTextAction("放弃", onBack, compact = true)
            },
        ) {
            Text("当前填写的内容不会保留。")
        }
    }
    if (state.confirm) {
        KitDialog(
            onDismissRequest = controller::dismissConfirm,
            title = "确认投稿",
            actions = {
                KitTextAction("再改改", controller::dismissConfirm, compact = true)
                KitTextAction("确认提交", controller::submit, compact = true)
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Text(state.title.trim(), fontWeight = FontWeight.SemiBold)
                    Text(dateLabel(state.date, state.endDate), color = Kit.colors.muted)
                    if (state.uploadedUrl != null) {
                        Text("附件 1 个", color = Kit.colors.muted)
                    }
                    Text("提交后进入审核，审核通过才会出现在大事记中。", color = Kit.colors.muted)
            }
        }
    }
}

@Composable
private fun AttachmentEditor(
    controller: MilestoneController,
    state: MilestoneComposeState,
    picker: dev.fishpi.mobile.compat.feed.FeedMediaPicker,
) {
    val focus = LocalFocusManager.current
    val editable = !state.submitting && !state.submitted && !state.unknown
    if (state.uploadId == null) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            item { KitChip("配图", false, { focus.clearFocus(); picker.gallery() }, enabled = editable) }
            item { KitChip("相机", false, { focus.clearFocus(); picker.camera() }, enabled = editable) }
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                KitIconTile(
                    if (state.isVideo) KitIcons.Link else KitIcons.Image,
                    Kit.colors.accent,
                    size = 36.dp,
                    flat = true,
                )
                Column(Modifier.weight(1f)) {
                    Text(if (state.isVideo) "视频附件" else "图片附件", color = Kit.colors.text)
                    Text(
                        when {
                            state.uploading -> if (state.uploadProgress >= 0) "上传中 ${state.uploadProgress}%" else "上传中…"
                            state.uploadedUrl != null -> "已上传，可提交"
                            state.uploadError != null -> state.uploadError
                            else -> "等待上传"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.uploadError != null) Kit.colors.danger else Kit.colors.muted,
                    )
                }
                KitTextAction("移除", { focus.clearFocus(); controller.removeAttachment() }, enabled = editable, compact = true)
            }
            if (state.uploadError != null && state.canRetry && editable) {
                KitTextAction("重试上传", { focus.clearFocus(); controller.retryAttachment() }, compact = true)
            }
            KitTextField(
                value = state.caption,
                onValueChange = controller::setCaption,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = "附件说明（可选）",
                enabled = editable,
            )
        }
    }
}

@Composable
private fun SubmissionsScreen(
    controller: MilestoneController,
    state: MilestoneSubmissionsState,
    onBack: () -> Unit,
) {
    val filters = listOf(
        "全部" to null,
        "待审核" to "pending",
        "已通过" to "approved",
        "已拒绝" to "rejected",
    )
    KitPageColumn {
        KitTopBar(
            title = "我的投稿",
            onBack = onBack,
            actions = { KitIconAction(KitIcons.Refresh, "刷新投稿", controller::refreshSubmissions) },
        )
        Column(Modifier.padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                items(filters) { (label, status) ->
                    KitChip(label, state.filter == status, { controller.setFilter(status) })
                }
            }
        }
        Box(Modifier.weight(1f)) {
            when {
                state.loading && state.rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    KitSkeletonList(rows = 2, avatar = false)
                }

                state.error != null && state.rows.isEmpty() -> KitEmpty(
                    title = "暂时无法读取投稿",
                    detail = state.error,
                    actionLabel = "重试",
                    onAction = controller::refreshSubmissions,
                )

                state.rows.isEmpty() -> KitEmpty(
                    title = "还没有投稿",
                    detail = "从大事记页右上角投稿，审核进度会显示在这里",
                    actionLabel = "去投稿",
                    onAction = controller::openCompose,
                )

                else -> SubmissionsList(controller, state)
            }
        }
    }
    state.detail?.let { detail ->
        SubmissionDetailDialog(detail = detail, onDismiss = controller::closeDetail)
    }
}

@Composable
private fun SubmissionsList(controller: MilestoneController, state: MilestoneSubmissionsState) {
    val listState = rememberLazyListState()
    PagingTrigger(listState, controller::olderSubmissions)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Kit.sizes.page,
            end = Kit.sizes.page,
            top = KitSpacing.sm,
            bottom = Kit.sizes.page + bottomBarContentPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(KitSpacing.md),
    ) {
        state.notice?.let { notice ->
            item(key = "notice") {
                Column(Modifier.fillMaxWidth().padding(vertical = KitSpacing.sm), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(notice, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
                    KitTextAction("知道了", controller::clearNotice, compact = true)
                }
            }
        }
        itemsIndexed(state.rows, key = { _, row -> row.event.id }) { index, row ->
            Column(Modifier.fillMaxWidth()) {
                SubmissionCard(row) { controller.openDetail(row.event.id) }
                if (index != state.rows.lastIndex) KitHairline()
            }
        }
        item(key = "paging") {
            PagingFooter(
                loadingOlder = state.loadingOlder,
                olderError = state.olderError,
                hasMore = state.hasMore,
                emptyLabel = "没有更早的投稿了",
                onLoadOlder = controller::olderSubmissions,
            )
        }
    }
}

@Composable
private fun PagingFooter(
    loadingOlder: Boolean,
    olderError: String?,
    hasMore: Boolean,
    emptyLabel: String,
    onLoadOlder: () -> Unit,
) {
    when {
        loadingOlder -> KitSkeletonList(rows = 1, avatar = false)
        olderError != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(olderError, style = MaterialTheme.typography.bodySmall, color = Kit.colors.danger)
            KitTextAction("重试加载更早", onLoadOlder, compact = true)
        }

        !hasMore -> Text(
            emptyLabel,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            color = Kit.colors.muted,
        )

        else -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            KitTextAction("加载更早", onLoadOlder, compact = true)
        }
    }
}

@Composable
private fun PagingTrigger(listState: LazyListState, onLoadOlder: () -> Unit) {
    val loadOlder by rememberUpdatedState(onLoadOlder)
    LaunchedEffect(listState) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            last to layout.totalItemsCount
        }.distinctUntilChanged().collect { (last, total) ->
            if (last >= total - 2) loadOlder()
        }
    }
}

@Composable
private fun SubmissionCard(row: MilestoneSubmission, onClick: () -> Unit) {
    val body = remember(row.event.id, row.content) { plainText(row.content, row.content) }
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = KitSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.event.title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Kit.colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            StatusBadge(row.status)
        }
        Text(dateLabel(row.event), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        if (body.isNotBlank()) {
            Text(
                body.take(120),
                style = MaterialTheme.typography.bodySmall,
                color = Kit.colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            "提交于 ${submittedLabel(row.createdAt)}",
            style = MaterialTheme.typography.labelSmall,
            color = Kit.colors.muted,
        )
    }
}

@Composable
private fun StatusBadge(status: String) {
    val label = statusLabel(status)
    val tint = statusTint(status)
    KitBadge(label, tint = tint)
}

@Composable
private fun SubmissionDetailDialog(detail: MilestoneSubmission, onDismiss: () -> Unit) {
    KitDialog(
        onDismissRequest = onDismiss,
        title = detail.event.title,
        actions = { KitTextAction("关闭", onDismiss, compact = true) },
    ) {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(detail.status)
                    Text(dateLabel(detail.event), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                }
                Text(
                    plainText(detail.content, detail.content),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Kit.colors.text,
                )
                Text(
                    "提交于 ${submittedLabel(detail.createdAt)} · 更新于 ${submittedLabel(detail.updatedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Kit.colors.muted,
                )
            }
    }
}

private sealed interface TimelineEntry {
    val key: String

    data class Year(val year: String) : TimelineEntry {
        override val key: String get() = "year:$year"
    }

    data class Month(val year: String, val month: String) : TimelineEntry {
        override val key: String get() = "month:$year-$month"
    }

    data class Event(val event: MilestoneEvent) : TimelineEntry {
        override val key: String get() = "event:${event.id}"
    }
}

private fun timelineEntries(events: List<MilestoneEvent>): List<TimelineEntry> {
    val result = ArrayList<TimelineEntry>(events.size + 8)
    var year = ""
    var month = ""
    events.forEach { event ->
        val eventYear = event.date.take(4)
        val eventMonth = event.date.drop(5).take(2)
        if (eventYear != year) {
            result += TimelineEntry.Year(eventYear)
            year = eventYear
            month = ""
        }
        if (eventMonth != month) {
            result += TimelineEntry.Month(eventYear, eventMonth)
            month = eventMonth
        }
        result += TimelineEntry.Event(event)
    }
    return result
}

private fun dateLabel(event: MilestoneEvent): String = dateLabel(event.date, event.endDate)

private fun dateLabel(date: String, endDate: String?): String {
    val start = chineseDate(date)
    val end = endDate?.takeIf { it.isNotBlank() }?.let(::chineseDate)
    return if (end != null) "$start 至 $end" else start
}

private fun chineseDate(raw: String): String {
    val parts = raw.split("-")
    if (parts.size != 3) return raw
    val month = parts[1].toIntOrNull() ?: return raw
    val day = parts[2].toIntOrNull() ?: return raw
    return "${parts[0]}年${month}月${day}日"
}

private fun plainText(event: MilestoneEvent): String = plainText(event.contentHtml, event.content)

private fun plainText(html: String, fallback: String): String {
    val source = html.ifBlank { fallback }
    val text = if (source.contains('<')) {
        runCatching { Html.fromHtml(source, Html.FROM_HTML_MODE_LEGACY).toString() }.getOrDefault(source)
    } else {
        source
    }
    return text.replace(Regex("\\s+"), " ").trim()
}

private fun statusLabel(status: String): String = when (status) {
    "pending" -> "待审核"
    "approved" -> "已通过"
    "rejected" -> "已拒绝"
    else -> status
}

@Composable
private fun statusTint(status: String): Color = when (status) {
    "pending" -> Kit.colors.warm
    "approved" -> Kit.colors.success
    "rejected" -> Kit.colors.danger
    else -> Kit.colors.muted
}

private fun submittedLabel(seconds: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(seconds * 1000))
