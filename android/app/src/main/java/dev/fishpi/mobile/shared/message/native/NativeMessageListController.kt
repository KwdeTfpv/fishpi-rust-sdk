package dev.fishpi.mobile.shared.message.native
import dev.fishpi.mobile.ui.dp

import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.fishpi.mobile.shared.message.ChatListItem

internal class NativeMessageListController {
    internal var recyclerView: RecyclerView? = null
    internal var adapter: NativeMessageAdapter? = null
    private var pendingScrollToBottom = false
    private var stickToBottom = false
    private var scrollRetryCount = 0
    private val maxScrollToBottomRetries = 8
    private var lastNearTop: Boolean? = null
    private var lastNearBottom: Boolean? = null
    private var lastVisibleRange: VisibleRange? = null
    private var pendingPrependAnchor: PrependAnchor? = null
    private var roomPrepend: RoomPrepend? = null
    private var roomTicket = 0L

    fun beginRoomPrepend(): Long {
        roomPrepend = null
        return ++roomTicket
    }

    fun completeRoomPrepend(ticket: Long, revision: Long, added: Set<String>) {
        if (roomTicket != ticket || added.isEmpty()) return
        val view = recyclerView ?: return
        if (view.scrollState != RecyclerView.SCROLL_STATE_IDLE) return
        val layout = view.layoutManager as? LinearLayoutManager ?: return
        val first = layout.findFirstVisibleItemPosition()
        val child = layout.findViewByPosition(first) ?: return
        val id = adapter?.currentItems?.getOrNull(first)?.message?.oId ?: return
        roomPrepend = RoomPrepend(revision, added, id, first, child.top - view.paddingTop)
    }

    fun restoreRoomPrepend(revision: Long, representative: (String) -> String?) {
        val anchor = roomPrepend ?: return
        if (revision < anchor.revision) return
        roomPrepend = null
        val view = recyclerView ?: return
        if (revision != anchor.revision || view.scrollState != RecyclerView.SCROLL_STATE_IDLE) return
        val items = adapter?.currentItems ?: return
        val id = representative(anchor.id) ?: return
        val index = items.indexOfFirst { it.message.oId == id }
        if (index <= anchor.index || items.take(index).none { it.message.oId in anchor.added }) return
        (view.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(index, anchor.offset)
    }
    internal var suppressEdgeDispatch = false

    internal val hasPendingScrollToBottom: Boolean
        get() = pendingScrollToBottom

    fun requestScrollToBottom() {
        pendingScrollToBottom = true
        scrollRetryCount = 0
        flushScrollToBottom()
    }

    fun beginStickToBottom() {
        stickToBottom = true
        requestScrollToBottom()
    }

    fun endStickToBottom() {
        stickToBottom = false
    }

    fun onContentLayoutChanged() {
        if (stickToBottom && !isNearBottom()) requestScrollToBottom()
    }

    fun onItemsChanged() {
        if (pendingScrollToBottom) {
            flushScrollToBottom()
        }
    }

    fun isNearBottom(): Boolean {
        val view = recyclerView ?: return true
        val count = adapter?.itemCount ?: view.adapter?.itemCount ?: 0
        if (count <= 0) {
            return true
        }
        val layout = view.layoutManager as? LinearLayoutManager
        val lastVisible = layout?.findLastVisibleItemPosition() ?: RecyclerView.NO_POSITION
        if (lastVisible != RecyclerView.NO_POSITION && lastVisible >= count - 2) {
            return true
        }
        if (!view.canScrollVertically(1)) {
            return true
        }
        val remaining = view.computeVerticalScrollRange() -
            view.computeVerticalScrollOffset() -
            view.computeVerticalScrollExtent()
        return remaining <= view.context.dp(96)
    }

    internal fun consumeNearTopChanged(value: Boolean): Boolean {
        if (lastNearTop == value) return false
        lastNearTop = value
        return true
    }

    internal fun consumeNearBottomChanged(value: Boolean): Boolean {
        if (lastNearBottom == value) return false
        lastNearBottom = value
        return true
    }

    internal fun consumeVisibleRangeChanged(first: Int, last: Int, count: Int): Boolean {
        val next = VisibleRange(first, last, count)
        if (lastVisibleRange == next) return false
        lastVisibleRange = next
        return true
    }

    fun capturePrependAnchor() {
        val view = recyclerView ?: return
        val items = adapter?.currentItems.orEmpty()
        if (items.isEmpty()) return
        val layout = view.layoutManager as? LinearLayoutManager ?: return
        val first = layout.findFirstVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION) return
        val child = layout.findViewByPosition(first) ?: return
        val item = items.getOrNull(first) ?: return
        pendingPrependAnchor = PrependAnchor(
            key = item.prependAnchorKey(),
            offset = child.top - view.paddingTop,
        )
    }

    internal fun restorePrependAnchorIfNeeded(): Boolean {
        val anchor = pendingPrependAnchor ?: return false
        val view = recyclerView ?: return false
        val layout = view.layoutManager as? LinearLayoutManager ?: return false
        val items = adapter?.currentItems.orEmpty()
        val index = items.indexOfFirst { it.prependAnchorKey() == anchor.key }
        if (index < 0) return false
        view.stopScroll()
        layout.scrollToPositionWithOffset(index, anchor.offset)
        pendingPrependAnchor = null
        return true
    }

    private fun flushScrollToBottom(): Boolean {
        val view = recyclerView ?: return false
        val count = adapter?.itemCount ?: view.adapter?.itemCount ?: 0
        if (count <= 0) {
            return false
        }
        view.post {
            if (!pendingScrollToBottom) return@post
            val latestCount = adapter?.itemCount ?: view.adapter?.itemCount ?: 0
            if (latestCount > 0) {
                view.stopScroll()
                val layout = view.layoutManager as? LinearLayoutManager
                if (layout != null) {
                    layout.scrollToPositionWithOffset(latestCount - 1, 0)
                } else {
                    view.scrollToPosition(latestCount - 1)
                }
                view.postOnAnimation {
                    val settledCount = adapter?.itemCount ?: view.adapter?.itemCount ?: 0
                    if (settledCount > 0) {
                        val atBottom = !view.canScrollVertically(1)
                        if (atBottom || scrollRetryCount >= maxScrollToBottomRetries) {
                            pendingScrollToBottom = false
                            scrollRetryCount = 0
                        } else {
                            scrollRetryCount += 1
                            view.postOnAnimation { flushScrollToBottom() }
                        }
                    }
                }
            }
        }
        return true
    }

    fun scrollToMessage(messageId: String) {
        val index = adapter?.currentItems?.indexOfFirst { it.message.oId == messageId } ?: -1
        if (index >= 0) {
            recyclerView?.post { recyclerView?.smoothScrollToPosition(index) }
        }
    }

    fun locateToMessage(messageId: String): Boolean {
        val view = recyclerView ?: return false
        val rows = adapter?.currentItems ?: return false
        val index = rows.indexOfFirst { it.message.oId == messageId }
        if (index < 0) return false
        endStickToBottom()
        pendingScrollToBottom = false
        scrollRetryCount = 0
        view.stopScroll()
        val layout = view.layoutManager as? LinearLayoutManager
        if (layout != null) layout.scrollToPositionWithOffset(index, view.height / 3) else view.scrollToPosition(index)
        return true
    }

}

private data class RoomPrepend(val revision: Long, val added: Set<String>, val id: String, val index: Int, val offset: Int)

private fun Int.dp(context: android.content.Context): Int =
    (this * context.resources.displayMetrics.density).toInt()

private data class VisibleRange(
    val first: Int,
    val last: Int,
    val count: Int,
)

private data class PrependAnchor(
    val key: String,
    val offset: Int,
)

private fun ChatListItem.prependAnchorKey(): String =
    message.oId.ifBlank { "${message.time}:${message.userName}:${message.content.hashCode()}" }
