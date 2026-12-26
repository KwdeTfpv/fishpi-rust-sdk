package dev.fishpi.mobile.ui.article

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.shared.content.safeMarkdownUrl
import dev.fishpi.mobile.domain.article.ArticleInteraction
import dev.fishpi.mobile.domain.article.ArticleReader
import dev.fishpi.mobile.domain.article.ReadingArticle
import dev.fishpi.mobile.domain.article.ReadingComment
import dev.fishpi.mobile.ui.components.FishPiAsyncImage
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.overlay.LocalMediaOverlay
import dev.fishpi.mobile.ui.overlay.rememberImagePreview
import dev.fishpi.mobile.ui.shell.HomeLayout
import kotlinx.coroutines.launch

@Composable
internal fun ArticleReaderPage(
    reader: ArticleReader,
    pendingTitle: String,
    layout: HomeLayout,
    onBack: () -> Unit,
    onOpenUser: (String) -> Unit,
    reading: Boolean,
    onShare: () -> Unit,
    onReport: () -> Unit,
    onReportComment: (String) -> Unit,
    onLink: (String) -> Unit,
    onGallery: () -> Unit,
    onCamera: () -> Unit,
    pluginMenu: @Composable () -> Unit,
    emojiTray: @Composable ((String) -> Unit) -> Unit,
) {
    val detail = reader.detail
    val bodyState = rememberLazyListState()
    val commentsState = rememberLazyListState()
    val pager = rememberPagerState(initialPage = if (reader.featuredId == null) 0 else 1, pageCount = { 2 })
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val media = LocalMediaOverlay.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<ArticleInteraction?>(null) }
    var target by remember { mutableStateOf<ReadingComment?>(null) }
    val c = Kit.colors
    val hero = detail?.imageUrls?.firstOrNull()?.let(::safeMarkdownUrl)
    val gallery = remember(detail?.imageUrls) { detail?.imageUrls?.mapNotNull(::safeMarkdownUrl)?.distinct().orEmpty() }
    val bodyVisible by remember(reader, pager, bodyState, media) {
        derivedStateOf {
            reader.visible && pager.currentPage == 0 && !pager.isScrollInProgress && media.request == null &&
                bodyState.layoutInfo.visibleItemsInfo.any { (it.key as? String)?.startsWith("prose-") == true && it.key != "prose-empty" }
        }
    }
    LaunchedEffect(reader, reading, bodyVisible, detail?.markdown, confirm) {
        if (reading && bodyVisible && confirm == null && !detail?.markdown.isNullOrBlank()) {
            kotlinx.coroutines.delay(1_000L)
            if (bodyVisible) reader.displayed()
        }
    }
    val rewardShown = detail != null && (detail.rewardPoint > 0 || detail.rewardedCount > 0 || detail.rewardContent.isNotBlank())
    LaunchedEffect(reader.visible, reader.sent) {
        if (reader.visible && reader.sent > 0) {
            focusManager.clearFocus()
            keyboard?.hide()
            reader.consumeSent()
            pager.animateScrollToPage(1)
            commentsState.animateScrollToItem(0)
        }
    }
    LaunchedEffect(reader.reply?.id) {
        if (reader.visible && reader.reply != null) {
            focus.requestFocus()
            keyboard?.show()
        }
    }
    KitPageColumn(background = c.bg) {
        if (detail == null) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(Kit.sizes.page), contentAlignment = Alignment.Center) {
                reader.error?.let { KitEmpty("无法阅读这篇帖子", it, "重试", reader::refresh) } ?: KitBrandLoading(
                    title = "正在打开帖子",
                    subtitle = pendingTitle.ifBlank { null },
                )
            }
        } else {
            reader.error?.let { reason ->
                Row(Modifier.padding(horizontal = Kit.sizes.page), verticalAlignment = Alignment.CenterVertically) {
                    Text(reason, Modifier.weight(1f), color = c.danger)
                    KitIconAction(KitIcons.Refresh, "重新加载", onClick = reader::refresh)
                }
            }
            val pagePad = when (layout) { HomeLayout.A -> Kit.sizes.page; HomeLayout.B -> KitSpacing.md; HomeLayout.C -> Kit.sizes.section }
            val byId = remember(reader.comments) { reader.comments.associateBy { it.id } }
            val prose = rememberArticleProseContent(detail.markdown, detail.imageUrls, detail.linkUrls, detail.contentHtml)
            val coverProgress by animateFloatAsState(
                targetValue = if (bodyState.firstVisibleItemIndex > 0) 1f else (bodyState.firstVisibleItemScrollOffset / 224f).coerceIn(0f, 1f),
                animationSpec = tween(180),
                label = "reader-cover",
            )
            val barProgress = if (pager.currentPage == 0 && hero != null) coverProgress else 1f
            Box(Modifier.weight(1f).fillMaxWidth()) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                if (page == 0) {
                    LazyColumn(
                        state = bodyState,
                        modifier = Modifier.fillMaxSize().dismissInputOnTouch { focusManager.clearFocus(); keyboard?.hide(); reader.reply = null },
                        contentPadding = PaddingValues(top = if (hero == null) 56.dp else 0.dp, bottom = KitSpacing.xl),
                    ) {
                        item(key = "head") {
                            Column(Modifier.fillMaxWidth().padding(bottom = KitSpacing.xl)) {
                                hero?.let { cover ->
                                    ArticleCover(
                                        cover = cover,
                                        height = when (layout) {
                                            HomeLayout.A -> 236.dp
                                            HomeLayout.B -> 224.dp
                                            HomeLayout.C -> 248.dp
                                        },
                                        onOpenCover = { media.open(gallery, 0, it) },
                                        byline = { ArticleCoverByline(reader, detail, onOpenUser) },
                                    )
                                }
                                KitMeasure(pagePad) {
                                    Column(Modifier.padding(top = if (hero != null) KitSpacing.md else 0.dp)) {
                                        ArticleMetadata(reader, detail, onOpenUser, showByline = hero == null)
                                    }
                                }
                            }
                        }

                        if (rewardShown) item(key = "reward") {
                            Column(Modifier.padding(bottom = KitSpacing.xl)) {
                                KitMeasure(pagePad) {
                                    RewardArea(
                                        detail = detail,
                                        canAct = reader.canAct,
                                        isAuthor = reader.isAuthor(detail.uid),
                                        onReward = { confirm = ArticleInteraction.Reward },
                                        onOpenUser = onOpenUser,
                                        onLink = onLink,
                                    )
                                }
                            }
                        }
                        if (detail.markdown.isBlank()) {
                            item(key = "prose-empty") {
                                KitMeasure(pagePad) {
                                    Box(Modifier.padding(bottom = KitSpacing.xl)) { Text("这篇帖子没有正文", color = c.muted) }
                                }
                            }
                        } else {
                            itemsIndexed(prose.tokens, key = { index, _ -> "prose-$index" }) { index, token ->
                                KitMeasure(pagePad) {
                                    Column(Modifier.padding(bottom = if (index == prose.tokens.lastIndex) KitSpacing.xl else KitSpacing.md)) {
                                        ArticleToken(token, prose.gallery, onOpenUser, onLink, prose.emojiImages)
                                    }
                                }
                            }
                        }
                        item(key = "comments-cta") {
                            KitMeasure(pagePad) {
                                Column {
                                    KitHairline(Modifier.padding(top = KitSpacing.md))
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clickable(onClickLabel = "查看评论") { scope.launch { pager.animateScrollToPage(1) } }
                                            .padding(vertical = KitSpacing.md),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(KitIcons.Chat, null, tint = c.muted, modifier = Modifier.size(18.dp))
                                        Text(
                                            "查看 ${detail.commentCount} 条评论",
                                            Modifier.weight(1f).padding(start = KitSpacing.sm),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Icon(KitIcons.KeyboardArrowRight, null, tint = c.muted, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = commentsState,
                        modifier = Modifier.fillMaxSize().dismissInputOnTouch { focusManager.clearFocus(); keyboard?.hide(); reader.reply = null },
                        contentPadding = PaddingValues(top = 52.dp, bottom = KitSpacing.xl),
                    ) {

                        item(key = "comments-head") {
                            KitMeasure(pagePad) {
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = KitSpacing.xs),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(if (reader.featured != null) "评论 · 热评置顶" else "全部评论", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = c.muted)
                                    KitIconAction(KitIcons.SwapVert, if (reader.oldest) "最早在前" else "最新在前", reader::sort, enabled = !reader.busy && !reader.loading)
                                    KitIconAction(KitIcons.Refresh, "刷新评论", reader::refresh, enabled = !reader.loading)
                                }
                            }
                        }
                        reader.featuredError?.let { reason ->
                            item(key = "featured-error") {
                                KitMeasure(pagePad) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(reason, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                                        KitTextAction("重试", reader::refresh, enabled = !reader.loading, compact = true)
                                    }
                                }
                            }
                        }
                        if (reader.comments.isEmpty() && reader.loading) {
                            item(key = "comments-loading") { KitMeasure(pagePad) { KitSkeletonList(rows = 3, modifier = Modifier.padding(top = KitSpacing.md)) } }
                        }
                        if (reader.comments.isEmpty() && !reader.loading && reader.error == null) {
                            item(key = "comments-empty") { KitMeasure(pagePad) { KitEmpty("还没有评论", if (reader.commentable) "来说点什么吧。" else "作者关闭了评论。") } }
                        }
                        items(reader.comments, key = { it.id }) { comment ->
                            KitMeasure(pagePad) {
                                val featured = comment.id == reader.featuredId
                                Column(if (featured) Modifier.fillMaxWidth().background(c.soft, RoundedCornerShape(Kit.sizes.card)).padding(KitSpacing.lg) else Modifier) {
                                    if (featured) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs), modifier = Modifier.padding(bottom = KitSpacing.sm)) {
                                            Icon(KitIcons.FormatQuote, null, Modifier.size(KitSpacing.lg), tint = c.accent)
                                            Text("社区热评", style = MaterialTheme.typography.labelLarge, color = c.text, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    ArticleComment(reader, comment, byId[comment.replyId], onOpenUser, onLink, { reader.reply = comment; focus.requestFocus(); keyboard?.show() }, { target = comment; confirm = ArticleInteraction.Thank }, { onReportComment(comment.id) })
                                    if (!featured) KitHairline(Modifier.padding(top = KitSpacing.md))
                                }
                            }
                        }
                        if (reader.hasMore) item(key = "comments-more") {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                KitTextAction(if (reader.loading) "正在读取评论…" else "加载更多评论", reader::more, enabled = !reader.loading && !reader.busy, compact = true)
                            }
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                ArticleOverlayBar(
                    progress = barProgress,
                    onBack = {
                        if (pager.currentPage == 1) scope.launch { pager.animateScrollToPage(0) } else onBack()
                    },
                    onShare = onShare,
                    onReport = onReport,
                    pluginMenu = pluginMenu,
                )

            }
            }
            if (reader.reviewFailed) KitTextAction("无法读取待核对评论，重试", reader::checkPending, enabled = !reader.checking)
            else reader.review?.let { summary ->
                val key = reader.reviewKey
                var show by remember(key) { mutableStateOf(false) }
                var stop by remember(key) { mutableStateOf(false) }
                if (stop) KitDialog(onDismissRequest = { stop = false }, title = "已人工核对评论？", confirmLabel = "结束核对",
                    confirmEnabled = !reader.busy && !reader.checking, onConfirm = { stop = false; reader.stopTracking(key) }) {
                    Text("将删除本机核对记录，不撤销或确认服务器操作。再次发送可能重复。\n\n$summary", Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page), verticalAlignment = Alignment.CenterVertically) {
                    Text("评论发送结果未确认", Modifier.weight(1f), color = c.danger)
                    KitTextAction("结束核对", { stop = true }, enabled = !reader.busy && !reader.checking, compact = true)
                    KitTextAction("原请求重试", { show = true }, enabled = reader.canAct && !reader.checking, compact = true)
                }
                if (show) KitDialog(onDismissRequest = { show = false }, title = "确认按原请求发送？", confirmLabel = "确认重试",
                    confirmEnabled = reader.canAct && !reader.checking, onConfirm = { show = false; reader.replayComment() }) {
                    Text("请先核对评论列表。若此前未送达，重试会实际发送以下评论；否则取回原回执。\n\n$summary", Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))
                }
            }
            ReadingDock(reader, detail, focus, onGallery, onCamera, { target = null; confirm = ArticleInteraction.Thank }, { reader.reply = null; focus.requestFocus(); keyboard?.show() }, emojiTray)
        }
    }
    confirm?.let { action ->
        var retry by remember { mutableIntStateOf(0) }
        var quote by remember(reader, action, target, retry, reader.visible) { mutableStateOf<ArticleReader.ThanksQuote?>(null) }
        var failed by remember(reader, action, target, retry, reader.visible) { mutableStateOf(false) }
        LaunchedEffect(reader, action, target, retry, reader.visible) {
            if (action == ArticleInteraction.Thank && reader.visible) {
                try { quote = reader.quote(target) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { failed = true }
            }
        }
        KitDialog(
            onDismissRequest = { confirm = null },
            title = if (action == ArticleInteraction.Reward) "确认打赏？" else "确认感谢？",
            confirmLabel = "确认",
            confirmEnabled = reader.canAct && (action == ArticleInteraction.Reward || reader.canThank(target, quote)),
            onConfirm = { reader.act(action, if (action == ArticleInteraction.Thank) target else null, quote); confirm = null; target = null },
        ) {
            Text(
                if (action == ArticleInteraction.Reward) "将支付 ${detail?.rewardPoint} 积分查看隐藏内容。"
                else when {
                    failed -> "无法取得感谢费用，未扣除积分。"
                    quote == null -> "正在查询感谢费用…"
                    !reader.canThank(target, quote) -> "当前无法感谢这条内容。费用：${quote?.cost} 积分。"
                    else -> "可以感谢${target?.label() ?: detail?.author.orEmpty()}的${if (target == null) "帖子" else "评论"}，将扣除 ${quote?.cost} 积分。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Kit.colors.muted,
            )
            if (failed) KitTextAction("重新报价", { retry++ }, compact = true)
        }
    }
}

@Composable
private fun RewardArea(
    detail: ReadingArticle,
    canAct: Boolean,
    isAuthor: Boolean,
    onReward: () -> Unit,
    onOpenUser: (String) -> Unit,
    onLink: (String) -> Unit,
) {
    val c = Kit.colors
    val unlocked = detail.rewarded || isAuthor
    if (!unlocked && detail.rewardPoint <= 0) return
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Kit.sizes.control))
            .background(c.soft)
            .drawBehind { drawRect(c.accent, size = Size(3.dp.toPx(), size.height)) },
    ) {
        if (unlocked) {
            Column(Modifier.padding(horizontal = KitSpacing.lg, vertical = KitSpacing.md)) {
                if (detail.rewardContent.isNotBlank()) {
                    ArticleProse(detail.rewardContent, emptyList(), emptyList(), onOpenUser, onLink, detail.rewardContentHtml)
                } else {
                    Text("作者没有设置打赏内容", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = canAct, onClickLabel = "打赏") { onReward() }
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = KitSpacing.lg, vertical = KitSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        "打赏 ${detail.rewardPoint} 积分后可见",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.muted,
                    )
                    if (detail.rewardedCount > 0) {
                        Text(
                            "已有 ${detail.rewardedCount} 人打赏",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.muted.copy(alpha = 0.78f),
                        )
                    }
                }
                Text(
                    "打赏",
                    Modifier.padding(start = KitSpacing.md),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (canAct) c.accent else c.muted,
                )
            }
        }
    }
}
@Composable
private fun ArticleCover(
    cover: String,
    height: androidx.compose.ui.unit.Dp,
    onOpenCover: (android.graphics.Bitmap?) -> Unit,
    byline: @Composable () -> Unit,
) {
    val preview = rememberImagePreview(cover)
    Box(Modifier.fillMaxWidth().height(height)) {
        Box(Modifier.fillMaxSize().clickable(onClickLabel = "查看封面") { onOpenCover(preview.frame()) }) {
            FishPiAsyncImage(cover, null, Modifier.fillMaxSize(), preview = preview)
        }
        Box(
            Modifier.fillMaxWidth().height(148.dp).align(Alignment.BottomCenter).background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.55f to Color.Black.copy(alpha = 0.28f),
                    1f to Color.Black.copy(alpha = 0.62f),
                ),
            ),
        )
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = Kit.sizes.page, end = Kit.sizes.page, bottom = KitSpacing.md)) {
            byline()
        }
    }
}

@Composable
private fun ArticleCoverByline(reader: ArticleReader, detail: ReadingArticle, onOpenUser: (String) -> Unit) {
    val author = detail.author.ifBlank { "匿名作者" }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        Box(Modifier.clickable(enabled = detail.authorUserName.isNotBlank(), onClickLabel = "查看作者") { onOpenUser(detail.authorUserName) }) {
            ArticleAvatar(detail.avatar, author, compact = true)
        }
        Column(
            Modifier.weight(1f).clickable(enabled = detail.authorUserName.isNotBlank(), onClickLabel = "查看作者") { onOpenUser(detail.authorUserName) },
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(author, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
            if (detail.time.isNotBlank()) Text("${detail.time} 发布", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.78f), maxLines = 1)
        }
        CoverWatch(reader, detail)
    }
}

@Composable
private fun CoverWatch(reader: ArticleReader, detail: ReadingArticle) {
    val c = Kit.colors
    val label = if (detail.watching) "已关注" else "关注"
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(c.surface.copy(alpha = 0.94f))
            .clickable(enabled = reader.canAct && !detail.watching, onClickLabel = label) { reader.act(ArticleInteraction.Watch) }
            .padding(horizontal = KitSpacing.md, vertical = 7.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c.text)
    }
}

@Composable
private fun ArticleOverlayBar(
    progress: Float,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onReport: () -> Unit,
    pluginMenu: @Composable () -> Unit,
) {
    val c = Kit.colors
    var more by remember { mutableStateOf(false) }
    val tint = lerp(Color.White, c.text, progress)
    Box(Modifier.fillMaxWidth().height(52.dp).background(c.bg.copy(alpha = progress))) {
        if (progress < 1f) {
            Box(
                Modifier.fillMaxWidth().height(96.dp).background(
                    Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.34f * (1f - progress)), 1f to Color.Transparent),
                ),
            )
        }
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(horizontal = KitSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReaderIcon(KitIcons.ChevronLeft, "返回", tint, onBack)
            Spacer(Modifier.weight(1f))
            pluginMenu()
            Box {
                ReaderIcon(KitIcons.MoreHoriz, "更多", tint) { more = true }
                KitDropdownMenu(more, { more = false }) {
                    KitDropdownItem("举报帖子", { more = false; onReport() }, leadingIcon = KitIcons.Info)
                }
            }
            ReaderIcon(KitIcons.Share, "分享帖子", tint, onShare)
        }
    }
}
@Composable
private fun ReaderIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = tint)
    }
}


@Composable
private fun KitMeasure(pagePad: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = pagePad), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 640.dp)) {
            Column(Modifier.fillMaxWidth()) { content() }
        }
    }
}

private fun Modifier.dismissInputOnTouch(onTouch: () -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press) onTouch()
        }
    }
}
