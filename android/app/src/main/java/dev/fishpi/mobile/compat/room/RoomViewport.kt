package dev.fishpi.mobile.compat.room

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.core.view.doOnPreDraw
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.fishpi.mobile.shared.message.native.NativeMessageListController
import kotlinx.coroutines.awaitCancellation

internal class RoomViewport(
    var messageId: String = "",
    var offset: Int = 0,
) {
    var restoring = messageId.isNotBlank()

    companion object {
        val Saver = listSaver<RoomViewport, Any>(
            save = { listOf(it.messageId, it.offset) },
            restore = { RoomViewport(it[0] as String, it[1] as Int) },
        )
    }
}

@Composable
internal fun rememberRoomViewport(): RoomViewport = rememberSaveable(saver = RoomViewport.Saver) { RoomViewport() }

@Composable
internal fun BindRoomViewport(
    viewport: RoomViewport,
    controller: NativeMessageListController,
    listVisible: Boolean,
    explicitTarget: Boolean,
    onNearBottom: (Boolean) -> Unit,
) {
    val latestTarget by rememberUpdatedState(explicitTarget)
    val notifyNearBottom by rememberUpdatedState(onNearBottom)
    LaunchedEffect(viewport, controller, listVisible) {
        if (!listVisible) return@LaunchedEffect
        val view = controller.recyclerView ?: withFrameNanos { controller.recyclerView } ?: return@LaunchedEffect
        val layout = view.layoutManager as? LinearLayoutManager ?: return@LaunchedEffect
        val listener = object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (viewport.restoring) return
                val first = layout.findFirstVisibleItemPosition()
                val child = layout.findViewByPosition(first) ?: return
                val position = view.getChildAdapterPosition(child)
                val item = controller.adapter?.currentItems?.getOrNull(position) ?: return
                viewport.messageId = if (view.canScrollVertically(1)) item.message.oId else ""
                viewport.offset = layout.getDecoratedTop(child) - view.paddingTop
            }
        }
        if (viewport.restoring) {
            val index = controller.adapter?.currentItems?.indexOfFirst { it.message.oId == viewport.messageId } ?: -1
            if (!latestTarget && index >= 0) layout.scrollToPositionWithOffset(index, viewport.offset)
        }
        val settle = view.doOnPreDraw {
            viewport.restoring = false
            notifyNearBottom(controller.isNearBottom())
            listener.onScrolled(view, 0, 0)
        }
        view.addOnScrollListener(listener)
        try {
            awaitCancellation()
        } finally {
            settle.removeListener()
            view.removeOnScrollListener(listener)
        }
    }
}
