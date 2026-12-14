package dev.fishpi.mobile.ui.notice

import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.bottomBarContentPadding
import dev.fishpi.mobile.ui.content.RichContent
import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.domain.notice.*
import dev.fishpi.mobile.ui.kit.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@Composable
internal fun NoticeCenterRoute(controller: NoticeController, onBack: () -> Unit, onPreferences: () -> Unit, onRoom: (String?) -> Unit, onArticle: (String) -> Unit, onUser: (String) -> Unit, onPoints: () -> Unit) {
    val state by controller.state.collectAsStateWithLifecycle()
    val detailState by controller.detail.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var confirmingClear by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose { controller.closeDetail() }
    }
    KitListPaging(
        listState = list,
        enabled = state.loaded && !state.loading,
        revision = state.nextPage,
        onLoadMore = controller::loadMore,
    )
    KitPageBox(background = Kit.colors.bg) {
        Column(Modifier.fillMaxSize()) {
            KitTopBar("通知", onBack, actions = {
                KitIconAction(KitIcons.Settings, "通知设置", onClick = onPreferences)
                KitIconAction(
                    KitIcons.CheckCircle,
                    if (state.clearing) "标记中" else "全部已读",
                    onClick = controller::markRead,
                    enabled = !state.clearing && (state.unread > 0 || state.rows.any { it.unread }),
                )
            })
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Kit.sizes.page,
                    end = Kit.sizes.page,
                    top = KitSpacing.sm,
                    bottom = KitSpacing.xl + bottomBarContentPadding(),
                ),
                verticalArrangement = Arrangement.Top,
            ) {
                item(key = "hero") {
                    Box(Modifier.padding(bottom = KitSpacing.md)) {
                        NoticeHero(
                            unread = state.unread,
                            countKnown = state.countKnown,
                            loading = state.loading,
                        )
                    }
                }
                item(key = "filters") {
                    Box(Modifier.padding(bottom = KitSpacing.md)) {
                    NoticeFilters(
                        group = state.group,
                        status = state.status,
                        onSelectGroup = {
                            controller.selectGroup(it)
                            scope.launch { list.animateScrollToItem(0) }
                        },
                        onSelectStatus = {
                            controller.selectStatus(it)
                            scope.launch { list.animateScrollToItem(0) }
                        },
                        onClearGroup = if (state.group == NoticeGroup.All) null else ({ confirmingClear = true }),
                    )
                    }
                }
                state.actionMessage?.let { message -> item(key = "action") { Box(Modifier.padding(bottom = KitSpacing.md)) { NoticeFeedback(message) } } }
                state.countError?.let { message -> item(key = "count-error") { Box(Modifier.padding(bottom = KitSpacing.md)) { NoticeFeedback("未读数同步失败：$message", controller::refresh) } } }
                state.listError?.let { message -> item(key = "list-error") { Box(Modifier.padding(bottom = KitSpacing.md)) { NoticeFeedback("列表刷新失败：$message", controller::refresh) } } }
                if (state.rows.isEmpty() && !state.loading && state.loaded) {
                    item(key = "empty") {
                        Box(Modifier.padding(bottom = KitSpacing.md)) {
                            KitEmpty(
                                title = if (state.status == NoticeStatus.Unread) "还没有未读通知" else "暂无通知",
                                actionLabel = "刷新",
                                onAction = controller::refresh,
                            )
                        }
                    }
                }
                itemsIndexed(state.rows, key = { _, row -> row.id.ifBlank { "row-${row.at}-${row.title}" } }) { index, row ->
                    NoticeRow(
                        row,
                        showDivider = index < state.rows.lastIndex,
                        onOpen = { controller.openDetail(row) },
                        onPrefetch = { controller.prefetchDetail(row) },
                    )
                }
            }
        }
    }
    detailState.summary?.let {
        NoticeDetail(
            state = detailState,
            onRetry = { controller.openDetail(detailState.notice ?: it) },
            onDismiss = controller::closeDetail,
            onRoom = onRoom,
            onArticle = onArticle,
            onUser = onUser,
            onPoints = onPoints,
        )
    }
    if (confirmingClear) {
        Dialog(onDismissRequest = { confirmingClear = false }) {
            KitCard(modifier = Modifier.fillMaxWidth()) {
                Text("清除「${state.group.label}」", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "将删除该分类下的全部通知，此操作不可撤销。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                    KitTextAction("取消", { confirmingClear = false })
                    KitTextAction("删除", {
                        confirmingClear = false
                        controller.deleteGroup(state.group)
                    }, enabled = !state.clearing)
                }
            }
        }
    }
}

@Composable
private fun NoticeHero(
    unread: Long,
    countKnown: Boolean,
    loading: Boolean,
) {
    val c = Kit.colors
    Column(Modifier.fillMaxWidth().padding(vertical = KitSpacing.xs), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("未读", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = c.muted)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            Text(
                if (countKnown) "$unread" else "—",
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-1).sp),
                fontWeight = FontWeight.Bold,
                color = c.text,
            )
            Text("条", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        if (loading) {
            KitProgressBar(progress = null, modifier = Modifier.fillMaxWidth().padding(top = KitSpacing.xs))
        }
    }
}

@Composable
private fun NoticeFilters(
    group: NoticeGroup,
    status: NoticeStatus,
    onSelectGroup: (NoticeGroup) -> Unit,
    onSelectStatus: (NoticeStatus) -> Unit,
    onClearGroup: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            NoticeGroup.entries.forEach { item ->
                KitChip(item.label, group == item, { onSelectGroup(item) })
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            KitTabRow(
                options = NoticeStatus.entries.map { it.label },
                selected = status.ordinal,
                onSelect = { index -> NoticeStatus.entries.getOrNull(index)?.let(onSelectStatus) },
                modifier = Modifier.weight(1f),
            )
            if (onClearGroup != null) KitTextAction("清除本类", onClearGroup, compact = true)
        }
    }
}

@Composable
private fun NoticeRow(item: CommunityNotice, showDivider: Boolean, onOpen: () -> Unit, onPrefetch: () -> Unit) {
    val tint = noticeTint(item.group)
    val fill = if (item.unread) Kit.colors.soft else Color.Transparent
    val press = remember { MutableInteractionSource() }
    LaunchedEffect(press) {
        press.interactions.collect { if (it is PressInteraction.Press) onPrefetch() }
    }

    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .background(fill)
                .clickable(
                    interactionSource = press,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = onOpen,
                )
                .padding(horizontal = KitSpacing.md, vertical = KitSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
        ) {
            Box {
                NoticeLead(item, tint)
                if (item.unread) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Kit.colors.accent)
                            .border(2.dp, Kit.colors.surface, CircleShape),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Text(
                        item.title,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (item.unread) FontWeight.Bold else FontWeight.Medium,
                        color = Kit.colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(item.time.ifBlank { "刚刚" }, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                }
                if (item.detail.isNotBlank()) {
                    Text(
                        item.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = Kit.colors.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.kind.isNotBlank()) KitBadge(item.kind, tint)
            }
        }
        if (showDivider) KitHairline(startIndent = 76.dp, endIndent = KitSpacing.md)
    }
}

@Composable
private fun NoticeLead(item: CommunityNotice, tint: Color) {
    val fallback: @Composable () -> Unit = {
        KitIconTile(
            icon = noticeIcon(item.group),
            tint = tint,
            size = 44.dp,
            shape = RoundedCornerShape(14.dp),
            filled = item.unread,
        )
    }
    val avatar = item.actor?.avatar.orEmpty()
    if (avatar.isBlank()) {
        fallback()
        return
    }
    SubcomposeAsyncImage(
        model = avatar,
        imageLoader = rememberFishPiImageLoader(),
        contentDescription = item.actor?.displayName?.ifBlank { "通知发送者头像" },
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(44.dp),
        loading = { fallback() },
        error = { fallback() },
        success = { SubcomposeAsyncImageContent(Modifier.clip(CircleShape)) },
    )
}

@Composable
private fun NoticeDetail(
    state: NoticeDetailState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onRoom: (String?) -> Unit,
    onArticle: (String) -> Unit,
    onUser: (String) -> Unit,
    onPoints: () -> Unit,
) {
    val item = state.notice ?: state.summary ?: return
    val reducedMotion = rememberReducedMotion()
    val uriHandler = LocalUriHandler.current
    var openError by remember(item.id) { mutableStateOf<String?>(null) }
    val target = remember(item) { noticeTarget(item) }
    val openWeb: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }.onFailure { openError = "没有可用的浏览器打开此链接。" }
    }
    Dialog(onDismissRequest = { if (!state.busy) onDismiss() }) {
        KitCard(
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .animateContentSize(animationSpec = tween(durationMillis = if (reducedMotion) 0 else 220)),
                verticalArrangement = Arrangement.spacedBy(KitSpacing.md),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                    KitIconTile(noticeIcon(item.group), noticeTint(item.group), size = 40.dp, shape = RoundedCornerShape(12.dp))
                    Text(
                        item.kind.ifBlank { item.group.label },
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Kit.colors.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(item.time.ifBlank { "刚刚" }, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted, maxLines = 1)
                }
                KitHairline()
                Text(
                    item.title,
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = Kit.colors.text,
                )
                val commentBody = item.comment?.let { it.contentHtml.ifBlank { it.content } }.orEmpty()
                val descriptionText = item.descriptionHtml.plainNoticeText()
                val titleText = item.title.trim()
                val showDescription = item.descriptionHtml.isNotBlank() && commentBody.isBlank() &&
                    descriptionText.isNotBlank() && descriptionText != titleText &&
                    descriptionText != item.article?.title?.trim().orEmpty()
                val showPlainDetail = item.detail.isNotBlank() && !showDescription && commentBody.isBlank() &&
                    item.detail.trim() != titleText
                if (state.loading && commentBody.isBlank() && !showDescription && !showPlainDetail &&
                    item.actor == null && item.article == null
                ) {
                    KitInlineLoading("正在加载详情…")
                }
                if (showDescription) {
                    RichContent(item.descriptionHtml, onOpenUser = {}, onOpenLink = openWeb)
                } else if (showPlainDetail) {
                    Text(item.detail, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
                }
                item.actor?.let { actor ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        val fallback: @Composable () -> Unit = { ActorInitial(actor, 36.dp) }
                        NoticeAvatar(actor.avatar, 36.dp, actor.displayName, fallback)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                actor.displayName.ifBlank { "匿名用户" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Kit.colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (actor.name.isNotBlank() && actor.name != actor.displayName) {
                                Text("@${actor.name}", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                            }
                        }
                    }
                }
                item.comment?.let { comment ->
                    if (comment.contentHtml.isNotBlank()) {
                        RichContent(comment.contentHtml, onOpenUser = {}, onOpenLink = openWeb)
                    } else if (comment.content.isNotBlank()) {
                        Text(comment.content, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
                    }
                }
                item.article?.let { article ->
                    Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                        if (item.comment != null) {
                            Text("原帖", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                        }
                        if (article.title.isNotBlank()) {
                            Text(
                                article.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Kit.colors.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (article.preview.isNotBlank()) {
                            Text(
                                article.preview,
                                style = MaterialTheme.typography.bodySmall,
                                color = Kit.colors.muted,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (!item.contentAvailable) {
                    Text("相关内容不可用", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                }
                state.error?.let { message -> NoticeFeedback("详情加载失败：$message", onRetry) }
                state.message?.let { message ->
                    Text(message, style = MaterialTheme.typography.bodySmall, color = Kit.colors.accent)
                }
                openError?.let { message ->
                    Text(message, style = MaterialTheme.typography.bodySmall, color = Kit.colors.warm)
                }
                KitHairline()
                if (target != null) {
                    KitButton(
                        when (target) {
                            is NoticeTarget.Room -> "进入聊天室"
                            is NoticeTarget.Article -> "打开帖子"
                            is NoticeTarget.User -> "查看用户"
                            NoticeTarget.Points -> "查看积分明细"
                            is NoticeTarget.Web -> "打开链接"
                        },
                        onClick = {
                            if (!state.busy) {
                                when (target) {
                                    is NoticeTarget.Article -> {
                                        onArticle(target.id)
                                        onDismiss()
                                    }
                                    is NoticeTarget.Room -> {
                                        onRoom(target.messageId)
                                        onDismiss()
                                    }
                                    is NoticeTarget.User -> {
                                        onUser(target.name)
                                        onDismiss()
                                    }
                                    NoticeTarget.Points -> {
                                        onPoints()
                                        onDismiss()
                                    }
                                    is NoticeTarget.Web -> {
                                        if (runCatching { uriHandler.openUri(target.url) }.isSuccess) onDismiss()
                                        else openError = "没有可用的浏览器打开此链接。"
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.busy,
                    )
                }
            }
        }
    }
}

@Composable
private fun NoticeAvatar(avatar: String, size: Dp, label: String, fallback: @Composable () -> Unit) {    if (avatar.isBlank()) {
        fallback()
        return
    }
    SubcomposeAsyncImage(
        model = avatar,
        imageLoader = rememberFishPiImageLoader(),
        contentDescription = label,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size),
        loading = { fallback() },
        error = { fallback() },
        success = { SubcomposeAsyncImageContent(Modifier.clip(CircleShape)) },
    )
}

@Composable
private fun ActorInitial(actor: NoticeActor, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Kit.colors.soft),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            actor.displayName.ifBlank { "?" }.take(1),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = Kit.colors.accent,
        )
    }
}

@Composable
private fun NoticeFeedback(message: String, retry: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Kit.colors.soft.copy(alpha = 0.60f)).padding(horizontal = KitSpacing.md, vertical = KitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        Icon(KitIcons.Info, null, tint = Kit.colors.accent, modifier = Modifier.size(18.dp))
        Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Kit.colors.text)
        if (retry != null) KitTextAction("重试", retry, compact = true)
    }
}

private sealed interface NoticeTarget {
    data class Article(val id: String) : NoticeTarget
    data class Room(val messageId: String?) : NoticeTarget
    data class User(val name: String) : NoticeTarget
    object Points : NoticeTarget
    data class Web(val url: String) : NoticeTarget
}

private fun noticeTarget(item: CommunityNotice): NoticeTarget? = when (val link = item.link) {
    is NoticeLink.Article -> NoticeTarget.Article(link.id)
    is NoticeLink.Room -> NoticeTarget.Room(link.messageId)
    is NoticeLink.User -> NoticeTarget.User(link.name)
    NoticeLink.Points -> NoticeTarget.Points
    is NoticeLink.Web -> NoticeTarget.Web(link.url)
    null -> item.url.takeIf { it.isNotBlank() }?.let { NoticeTarget.Web(it) }
}

private fun noticeIcon(group: NoticeGroup) = when (group) {
    NoticeGroup.Comment, NoticeGroup.Reply -> KitIcons.ChatBubbleOutline
    NoticeGroup.AtMe -> KitIcons.AlternateEmail
    NoticeGroup.Following -> KitIcons.Person
    NoticeGroup.Points -> KitIcons.Payments
    NoticeGroup.Broadcast -> KitIcons.Forum
    else -> KitIcons.NotificationsNone
}

@Composable
private fun noticeTint(group: NoticeGroup) = when (group) {
    NoticeGroup.Comment, NoticeGroup.Reply -> Kit.colors.accent
    NoticeGroup.AtMe -> Kit.colors.cool
    NoticeGroup.Following -> Kit.colors.success
    NoticeGroup.Points -> Kit.colors.warm
    NoticeGroup.Broadcast -> Kit.colors.cool
    NoticeGroup.System -> Kit.colors.muted
    NoticeGroup.Other -> Kit.colors.muted
    NoticeGroup.All -> Kit.colors.accent
}

private fun String.plainNoticeText(): String =
    replace(Regex("<[^>]*>"), " ").replace("&nbsp;", " ").replace(Regex("\\s+"), " ").trim()


