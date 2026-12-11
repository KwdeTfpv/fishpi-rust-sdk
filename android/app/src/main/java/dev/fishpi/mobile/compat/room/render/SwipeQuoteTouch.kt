package dev.fishpi.mobile.compat.room.render

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import androidx.recyclerview.widget.RecyclerView
import dev.fishpi.mobile.data.SwipeQuote
import dev.fishpi.mobile.shared.message.ChatListItem
import dev.fishpi.mobile.shared.message.canQuote
import kotlin.math.abs
import kotlin.math.min

internal class SwipeQuoteTouch(
    private val items: () -> List<ChatListItem>,
    private val onQuote: (ChatListItem) -> Unit,
) : RecyclerView.OnItemTouchListener {
    var setting: SwipeQuote = SwipeQuote.Off
    var triggerDp: Int = 56
    var accentColor: Int = 0

    private var downX = 0f
    private var downY = 0f
    private var slop = 0
    private var active: RecyclerView.ViewHolder? = null
    private var translation = 0f
    private var hapticFired = false
    private var rebound: ValueAnimator? = null
    private var reboundTarget: View? = null

    val activeView: View? get() = active?.itemView
    val currentTranslation: Float get() = translation

    fun triggerPx(view: View): Float {
        val density = view.resources.displayMetrics.density
        return (triggerDp * density).coerceIn(16f * density, maxDistance(view) * .96f)
    }

    private fun maxDistance(view: View): Float {
        val density = view.resources.displayMetrics.density
        return min(view.width * .45f, 168f * density)
    }

    private fun matchesDirection(dx: Float): Boolean = when (setting) {
        SwipeQuote.Right -> dx > 0f
        SwipeQuote.Left -> dx < 0f
        SwipeQuote.Off -> false
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        if (setting == SwipeQuote.Off) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                rebound?.cancel()
                rebound = null
                reboundTarget?.translationX = 0f
                reboundTarget = null
                downX = e.x
                downY = e.y
                slop = ViewConfiguration.get(rv.context).scaledTouchSlop
                active = null
                translation = 0f
                hapticFired = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (active != null) return true
                val dx = e.x - downX
                val dy = e.y - downY
                if (abs(dx) <= slop || abs(dx) <= abs(dy) || !matchesDirection(dx)) return false
                val holder = rv.findChildViewUnder(downX, downY)
                    ?.let { rv.getChildViewHolder(it) }
                    ?: return false
                val item = items().getOrNull(holder.bindingAdapterPosition) ?: return false
                if (item.revoked || !item.message.canQuote()) return false
                active = holder
                translation = 0f
                rv.parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
        }
        return false
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        val holder = active ?: return
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - downX
                val max = maxDistance(holder.itemView)
                translation = if (matchesDirection(dx)) dx.coerceIn(-max, max) else 0f
                holder.itemView.translationX = translation
                if (!hapticFired && abs(translation) >= triggerPx(holder.itemView)) {
                    hapticFired = true
                    holder.itemView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                rv.invalidate()
            }
            MotionEvent.ACTION_UP -> finish(rv, holder, commit = true)
            MotionEvent.ACTION_CANCEL -> finish(rv, holder, commit = false)
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit

    private fun finish(rv: RecyclerView, holder: RecyclerView.ViewHolder, commit: Boolean) {
        val view = holder.itemView
        val from = translation
        val item = items().getOrNull(holder.bindingAdapterPosition)
        active = null
        translation = 0f
        rv.parent?.requestDisallowInterceptTouchEvent(false)
        val triggered = commit && item != null && !item.revoked && item.message.canQuote() &&
            abs(from) >= triggerPx(view)
        if (ValueAnimator.areAnimatorsEnabled() && abs(from) > 0f) {
            reboundTarget = view
            rebound = ValueAnimator.ofFloat(from, 0f).apply {
                duration = 160
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    view.translationX = it.animatedValue as Float
                    rv.invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        view.translationX = 0f
                        rv.invalidate()
                        if (rebound === animation) {
                            rebound = null
                            reboundTarget = null
                        }
                    }
                })
                start()
            }
        } else {
            view.translationX = 0f
            rv.invalidate()
        }
        if (triggered) onQuote(item)
    }
}

internal class SwipeQuoteDecoration(
    private val touch: SwipeQuoteTouch,
) : RecyclerView.ItemDecoration() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val view = touch.activeView ?: return
        val drawn = touch.currentTranslation
        if (drawn == 0f || touch.accentColor == 0) return
        val density = view.resources.displayMetrics.density
        val pad = 4f * density
        val fraction = (abs(drawn) / touch.triggerPx(view)).coerceIn(0f, 1f)
        val left: Float
        val right: Float
        if (drawn > 0) {
            left = view.left + pad
            right = view.left + drawn - pad
        } else {
            left = view.left + view.width + drawn + pad
            right = view.left + view.width - pad
        }
        if (right - left < 24f * density) return
        paint.color = touch.accentColor
        paint.alpha = (46 * fraction).toInt().coerceIn(0, 255)
        val radius = 12f * density
        canvas.drawRoundRect(left, view.top + pad, right, view.bottom - pad, radius, radius, paint)
        paint.alpha = (235 * fraction).toInt().coerceIn(0, 255)
        paint.textSize = 13f * density
        val label = "引用"
        val labelWidth = paint.measureText(label)
        val x = if (drawn > 0) left + 12f * density else right - 12f * density - labelWidth
        val baseline = view.top + view.height / 2f - (paint.ascent() + paint.descent()) / 2f
        canvas.drawText(label, x, baseline, paint)
    }
}
