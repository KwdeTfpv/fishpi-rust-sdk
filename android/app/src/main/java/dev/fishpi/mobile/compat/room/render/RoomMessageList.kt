package dev.fishpi.mobile.compat.room.render

import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.fishpi.mobile.LocalFishPiPalette
import dev.fishpi.mobile.LocalFishPiThemeTokens
import dev.fishpi.mobile.chatui.ChatMarkdownRenderCache
import dev.fishpi.mobile.chatui.MarkwonChatRenderer
import dev.fishpi.mobile.data.ChatRoomMessage
import dev.fishpi.mobile.data.SwipeQuote
import dev.fishpi.mobile.ui.article.LocalArticleLinkSummaries
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.shared.message.ChatListItem
import dev.fishpi.mobile.shared.message.native.MessageActionAnchor
import dev.fishpi.mobile.shared.message.native.NativeMessageAdapter
import dev.fishpi.mobile.shared.message.native.NativeMessageListController
import dev.fishpi.mobile.shared.message.native.NativeMessageTheme
import dev.fishpi.mobile.ui.overlay.PlaybackSession
import dev.fishpi.mobile.ui.shell.LocalHomeLayout

@Composable
internal fun RoomMessageList(
    items: List<ChatListItem>, selfUsername: String, showAvatars: Boolean,
    scrollToBottomRequest: Int, allowScrollToBottom: Boolean, redPacketJumpTargetId: String?,
    location: dev.fishpi.mobile.feature.chat.RoomLocation? = null, onLocateMessageHandled: ((Int) -> Boolean)? = null,
    active: Boolean, modifier: Modifier, onNearBottomChanged: (Boolean) -> Unit,
    onNearTopChanged: (Boolean) -> Unit, onVisibleRangeChanged: (Int, Int, Int) -> Unit,
    onImageClick: dev.fishpi.mobile.ui.overlay.OpenMessageImage, onLinkClick: (String) -> Unit,
    onLongPress: (MessageActionAnchor) -> Unit, onAvatarClick: (String) -> Unit,
    onAvatarLongPress: (String) -> Unit, onRedPacketClick: (ChatRoomMessage) -> Unit,
    onRedPacketGestureClick: (ChatRoomMessage, Int) -> Unit, onReactionClick: (ChatRoomMessage, String) -> Unit,
    onRepeatClick: (ChatRoomMessage) -> Unit, onVideoFullscreenClick: (String, PlaybackSession) -> Unit,
    onTapBlankArea: () -> Unit, controller: NativeMessageListController,
    scrollToBottomMinItems: Int = 0,
    automaticScroll: Boolean = false,
    swipeQuote: SwipeQuote = SwipeQuote.Off,
    swipeQuoteTriggerDp: Int = 56,
    onSwipeQuote: ((ChatRoomMessage) -> Unit)? = null,
    historyRevision: Long? = null,
    representativeId: (String) -> String? = { it },
) {
    val layout = LocalHomeLayout.current
    val palette = LocalFishPiPalette.current
    val tokens = LocalFishPiThemeTokens.current
    val summaries by rememberUpdatedState(LocalArticleLinkSummaries.current)
    val theme = remember(palette, tokens) { NativeMessageTheme.forChat(palette, tokens) }
    val context = LocalContext.current
    val loader = rememberFishPiImageLoader()
    val cache = remember(controller) { ChatMarkdownRenderCache() }
    val scope = remember(controller) { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    val link by rememberUpdatedState(onLinkClick)
    val avatar by rememberUpdatedState(onAvatarClick)
    val markdown = remember(context, theme) { MarkwonChatRenderer(context, theme, cache, scope, { link(it) }, { avatar(it) }) }
    val image by rememberUpdatedState(onImageClick)
    val press by rememberUpdatedState(onLongPress)
    val mention by rememberUpdatedState(onAvatarLongPress)
    val packet by rememberUpdatedState(onRedPacketClick)
    val gesture by rememberUpdatedState(onRedPacketGestureClick)
    val react by rememberUpdatedState(onReactionClick)
    val repeatMessage by rememberUpdatedState(onRepeatClick)
    val video by rememberUpdatedState(onVideoFullscreenClick)
    val blank by rememberUpdatedState(onTapBlankArea)
    val rows = remember(controller) {
        RoomRows(NativeMessageAdapter(theme, markdown, loader, selfUsername, showAvatars,
            { image(it) }, { link(it) }, { press(it) }, { avatar(it) }, { mention(it) },
            { packet(it) }, { a, b -> gesture(a, b) }, { a, b -> react(a, b) }, { repeatMessage(it) },
            { a, b -> video(a, b) }, findArticle = { summaries?.find(it) }), layout, theme)
    }
    val swipeSetting by rememberUpdatedState(swipeQuote)
    val swipeTriggerDp by rememberUpdatedState(swipeQuoteTriggerDp)
    val quoteBySwipe by rememberUpdatedState(onSwipeQuote)
    val swipeTouch = remember(controller) {
        SwipeQuoteTouch({ rows.native.currentItems }) { item -> quoteBySwipe?.invoke(item.message) }
    }
    val swipeDecoration = remember(controller) { SwipeQuoteDecoration(swipeTouch) }
    SideEffect {
        swipeTouch.setting = swipeSetting
        swipeTouch.triggerDp = swipeTriggerDp
        swipeTouch.accentColor = theme.accent
    }
    val edges by rememberUpdatedState<(RecyclerView) -> Unit> { view ->
        val lm = view.layoutManager as LinearLayoutManager
        val first = lm.findFirstVisibleItemPosition(); val last = lm.findLastVisibleItemPosition()
        if (active && !controller.suppressEdgeDispatch && (rows.itemCount == 0 || (first >= 0 && last >= 0))) {
            val top = first <= 2 || !view.canScrollVertically(-1)
            val bottom = controller.isNearBottom()
            if (controller.consumeNearTopChanged(top)) onNearTopChanged(top)
            if (controller.consumeNearBottomChanged(bottom)) onNearBottomChanged(bottom)
            if (controller.consumeVisibleRangeChanged(first, last, rows.itemCount)) onVisibleRangeChanged(first, last, rows.itemCount)
        }
    }
    var handled by remember { mutableIntStateOf(scrollToBottomRequest) }
    var initialized by remember { mutableStateOf(false) }
    AndroidView(modifier = modifier, factory = { ctx ->
        RecyclerView(ctx).apply {
            layoutManager = LinearLayoutManager(ctx).also { it.stackFromEnd = true }
            itemAnimator = null
            setItemViewCacheSize(12)
            adapter = rows
            addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
                override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                    if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                        controller.endStickToBottom()
                        controller.beginRoomPrepend()
                    }
                    return false
                }
            })
            addOnItemTouchListener(swipeTouch)
            addItemDecoration(swipeDecoration)
            controller.recyclerView = this
            controller.adapter = rows.native
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) blank()
                false
            }
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(view: RecyclerView, dx: Int, dy: Int) {
                    if (dy != 0) controller.beginRoomPrepend()
                    edges(view)
                }
                override fun onScrollStateChanged(view: RecyclerView, newState: Int) {
                    if (newState != RecyclerView.SCROLL_STATE_IDLE) controller.beginRoomPrepend()
                    if (newState == RecyclerView.SCROLL_STATE_DRAGGING) controller.onUserDrag()
                    edges(view)
                }
            })
            val settled = Runnable { controller.suppressEdgeDispatch = false; edges(this) }
            addOnLayoutChangeListener { _, _, t, _, b, _, oldT, _, oldB ->
                if (b - t != oldB - oldT) {
                    controller.suppressEdgeDispatch = true
                    removeCallbacks(settled)
                    postDelayed(settled, 50)
                    controller.onContentLayoutChanged()
                }
            }
            viewTreeObserver.addOnPreDrawListener {
                controller.onContentLayoutChanged()
                true
            }
        }
    }, update = { view ->
        rows.layout = layout
        rows.theme = theme
        val styleChanged = rows.native.updatePresentation(theme, markdown, loader, selfUsername, showAvatars)
        if (active) {
            val changed = rows.native.submit(items)
            if (historyRevision != null) controller.restoreRoomPrepend(historyRevision, representativeId)
            else if (changed) controller.restorePrependAnchorIfNeeded()
            if (!initialized && items.isNotEmpty()) {
                initialized = true
                handled = scrollToBottomRequest
                if (allowScrollToBottom) controller.beginStickToBottom()
            }
            if (allowScrollToBottom && scrollToBottomRequest > handled && items.size >= scrollToBottomMinItems) {
                handled = scrollToBottomRequest
                controller.requestScrollToBottom(automatic = automaticScroll)
            }
            if (location != null) {
                handled = scrollToBottomRequest
                controller.endStickToBottom()
            }
            if (changed || styleChanged || controller.hasPendingScrollToBottom) view.postOnAnimation {
                controller.onItemsChanged(); edges(view)
            }
        } else {
            PlaybackSession.pauseInlineIn(view)
        }
    })
    val representative = location?.messageId?.let(representativeId)
    LaunchedEffect(controller, active, location, representative) {
        if (!active || location == null || representative == null || onLocateMessageHandled == null) return@LaunchedEffect
        val view = controller.recyclerView ?: withFrameNanos { controller.recyclerView } ?: return@LaunchedEffect
        val layoutManager = view.layoutManager as LinearLayoutManager
        controller.beginRoomPrepend()
        for (attempt in 1..8) {
            do {
                withFrameNanos { }
            } while (!view.isAttachedToWindow || view.height == 0 || view.isComputingLayout)
            if (!controller.locateToMessage(representative)) continue
            do {
                withFrameNanos { }
            } while (view.isLayoutRequested || view.hasPendingAdapterUpdates())
            if (!view.isShown) continue
            val index = rows.native.currentItems.indexOfFirst { it.message.oId == representative }
            if (index < 0) continue
            val child = layoutManager.findViewByPosition(index) ?: continue
            if (view.getChildAdapterPosition(child) != index || child.bottom <= view.paddingTop || child.top >= view.height - view.paddingBottom) continue
            if (onLocateMessageHandled(location.request)) rows.native.flashMessage(representative)
            break
        }
    }
    DisposableEffect(controller) {
        onDispose {
            controller.recyclerView?.let {
                it.removeOnItemTouchListener(swipeTouch)
                it.removeItemDecoration(swipeDecoration)
            }
            controller.beginRoomPrepend()
            controller.endStickToBottom()
            controller.recyclerView?.adapter = null
            controller.recyclerView = null
            controller.adapter = null
            controller.suppressEdgeDispatch = false
            scope.cancel()
            cache.clear()
        }
    }
}
