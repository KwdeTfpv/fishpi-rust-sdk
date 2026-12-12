package dev.fishpi.mobile.compat.room.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import dev.fishpi.mobile.shared.message.native.ChatAppearanceSupport
import dev.fishpi.mobile.shared.message.native.ChatAvatarState
import dev.fishpi.mobile.shared.message.native.NativeArticleLinkCard
import dev.fishpi.mobile.shared.message.native.NativeMessageAdapter
import dev.fishpi.mobile.shared.message.native.NativeMessageRowView
import dev.fishpi.mobile.shared.message.native.NativeMessageTheme
import dev.fishpi.mobile.shared.message.native.NativeMessageViewHolder
import dev.fishpi.mobile.ui.shell.HomeLayout
import android.graphics.Color
import kotlin.math.roundToInt

internal class RoomRows(
    val native: NativeMessageAdapter,
    var layout: HomeLayout,
    var theme: NativeMessageTheme,
) : RecyclerView.Adapter<NativeMessageViewHolder>() {
    private val changes = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = notifyDataSetChanged()
        override fun onItemRangeInserted(start: Int, count: Int) = notifyItemRangeInserted(start, count)
        override fun onItemRangeRemoved(start: Int, count: Int) = notifyItemRangeRemoved(start, count)
        override fun onItemRangeChanged(start: Int, count: Int, payload: Any?) = notifyItemRangeChanged(start, count, payload)
        override fun onItemRangeMoved(from: Int, to: Int, count: Int) = notifyItemMoved(from, to)
    }

    private val dividers = object : RecyclerView.ItemDecoration() {
        val paint = Paint()
        override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
            if (layout != HomeLayout.C) return
            paint.color = theme.bubbleBorder
            for (i in 0 until parent.childCount) {
                val row = parent.getChildAt(i)
                val y = row.bottom - .5f
                canvas.drawLine(row.paddingLeft.toFloat(), y, (row.width - row.paddingRight).toFloat(), y, paint)
            }
        }
    }
    private var host: RecyclerView? = null
    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        host = recyclerView
        recyclerView.addItemDecoration(dividers)
        native.registerAdapterDataObserver(changes)
    }
    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        native.unregisterAdapterDataObserver(changes)
        recyclerView.removeItemDecoration(dividers)
        host = null
    }
    init { setHasStableIds(true) }
    override fun getItemId(position: Int) = native.getItemId(position)
    override fun getItemViewType(position: Int) = native.getItemViewType(position)
    override fun getItemCount() = native.itemCount
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = native.onCreateViewHolder(parent, viewType)
    override fun onViewRecycled(holder: NativeMessageViewHolder) = native.onViewRecycled(holder)
    override fun onViewAttachedToWindow(holder: NativeMessageViewHolder) = native.onViewAttachedToWindow(holder)
    override fun onViewDetachedFromWindow(holder: NativeMessageViewHolder) = native.onViewDetachedFromWindow(holder)

    override fun onBindViewHolder(holder: NativeMessageViewHolder, position: Int) {
        native.onBindViewHolder(holder, position)
        present(holder, position)
    }
    override fun onBindViewHolder(holder: NativeMessageViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty() || payloads.any { it !is dev.fishpi.mobile.shared.message.MessageRowChange }) { onBindViewHolder(holder, position); return }
        native.onBindViewHolder(holder, position, payloads)
        val mask = payloads.fold(0) { bits, p -> bits or (p as dev.fishpi.mobile.shared.message.MessageRowChange).bits }
        val changes = dev.fishpi.mobile.shared.message.MessageRowChange
        if (mask and (changes.Body or changes.Avatar or changes.Appearance or changes.Meta or changes.Separator) != 0) present(holder, position)
    }
    private fun present(holder: NativeMessageViewHolder, position: Int) {
        val root = holder.itemView as LinearLayout
        val d = root.resources.displayMetrics.density
        fun dp(value: Int) = (value * d).roundToInt()
        val gutter = dp(when (layout) { HomeLayout.A -> 14; HomeLayout.B -> 10; HomeLayout.C -> 12 })
        val space = dp(when (layout) { HomeLayout.A -> 7; HomeLayout.B -> 9; HomeLayout.C -> 13 })
        root.setPadding(gutter, space, gutter, space)
        val message = native.currentItems[position].message
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child is TextView) child.setTextColor(theme.weakText)
            val row = child as? NativeMessageRowView ?: continue
            val mine = row.gravity and Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK == Gravity.END
            val avatar = row.avatar
            if (avatar.parent === row) {
                val size = 32
                val radius = size * .3f
                val background = GradientDrawable().apply { setColor(theme.clientBackground); cornerRadius = radius * d }
                avatar.bind(ChatAvatarState(
                    userName = message.userName, avatarUrl = message.userAvatarURL,
                    initial = message.userName.ifBlank { message.displayName }.trim().take(1).ifBlank { "鱼" },
                    appearance = message.appearance, mine = mine, darkChrome = Color.luminance(theme.bubbleText) > .5f,
                    themedInnerSizePx = dp(size), fallbackTextColor = theme.authorName,
                    fallbackTextSizePx = dp(size / 2).toFloat(), defaultBackground = background,
                    defaultInnerRadiusDp = radius, innerBackground = background, topMarginPx = 0,
                ))
                val lp = avatar.layoutParams as LinearLayout.LayoutParams
                lp.setMargins(0, 0, 0, 0)
                avatar.layoutParams = lp
            }
            val rowWidth = host?.width?.takeIf { it > 0 }
                ?: root.width.takeIf { it > 0 }
                ?: root.resources.displayMetrics.widthPixels
            val available = (rowWidth - gutter * 2).coerceAtLeast(0)
            val column = row.bubble.parent as LinearLayout
            val cp = column.layoutParams as LinearLayout.LayoutParams
            val gap = if (avatar.parent === row) dp(8 - ChatAppearanceSupport.RoomAvatarSlotRingDp) else 0
            cp.setMargins(if (mine) 0 else gap, 0, if (mine) gap else 0, 0)
            column.layoutParams = cp
            val author = column.getChildAt(0) as LinearLayout
            author.layoutParams = LinearLayout.LayoutParams(-2, -2)
            author.setPadding(dp(2), 0, dp(2), 0)
            (author.getChildAt(0) as TextView).typeface = Typeface.DEFAULT
            val bubble = row.bubble
            if (bubble.usesDefaultSkin) {
                val small = dp(5).toFloat(); val large = dp(17).toFloat()
                val left = if (mine) large else small; val right = if (mine) small else large
                bubble.background = GradientDrawable().apply {
                    setColor(if (mine) theme.outgoingBubble else theme.incomingBubble)
                    setStroke(dp(1).coerceAtLeast(1), theme.bubbleBorder)
                    cornerRadii = floatArrayOf(left, left, right, right, large, large, large, large)
                }
                bubble.elevation = d
            } else bubble.elevation = 0f
            val fraction = when (layout) { HomeLayout.A -> .76f; HomeLayout.B -> .86f; HomeLayout.C -> .82f }
            val budget = ((available * fraction).toInt() - dp(24))
                .coerceAtMost(available - dp(80))
                .coerceAtLeast(0)
            for (j in 0 until bubble.content.childCount) {
                when (val body = bubble.content.getChildAt(j)) {
                    is NativeArticleLinkCard -> body.widthBudget = budget.coerceAtLeast(0)
                    is TextView -> {
                        if (budget > 0) body.maxWidth = budget
                        body.setLineSpacing(0f, 1.22f)
                    }
                }
            }
            val metadata = column.getChildAt(column.indexOfChild(bubble) + 1) as? LinearLayout
            val line = metadata?.getChildAt(0) as? LinearLayout
            line?.alpha = 1f
            if (line != null) for (j in 0 until line.childCount) {
                val dot = line.getChildAt(j) as? TextView ?: continue
                if (dot.text == "·") dot.visibility = View.GONE
            }
        }
    }
}
