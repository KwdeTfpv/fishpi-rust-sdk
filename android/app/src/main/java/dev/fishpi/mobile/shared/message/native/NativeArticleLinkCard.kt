package dev.fishpi.mobile.shared.message.native

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import dev.fishpi.mobile.domain.article.ArticleLinkSummary
import kotlin.math.roundToInt

internal class NativeArticleLinkCard(
    context: Context,
    theme: NativeMessageTheme,
    summary: ArticleLinkSummary,
) : LinearLayout(context) {
    var widthBudget: Int = 0
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    init {
        orientation = VERTICAL
        isFocusable = true
        val density = resources.displayMetrics.density
        fun px(dp: Float) = (dp * density).roundToInt()
        background = GradientDrawable().apply {
            cornerRadius = theme.radiusBoxDp * density
            setColor(theme.linkCardFill)
            setStroke(maxOf(1, px(theme.borderWidthDp)), theme.linkCardBorder)
        }
        val paddingH = px(theme.spacingControlDp)
        val paddingV = px(theme.spacingControlDp * 0.8f)
        setPadding(paddingH, paddingV, paddingH, paddingV)
        foreground = TypedValue().let { value ->
            if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)) context.getDrawable(value.resourceId) else null
        }
        fun line(value: String, color: Int, size: Float, lines: Int, face: Typeface, space: Int) {
            if (value.isBlank()) return
            addView(TextView(context).apply {
                text = value
                setTextColor(color)
                textSize = size
                maxLines = lines
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                typeface = face
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = space })
        }
        val label = "摸鱼派 · 帖子"
        val gap = px(theme.spacingMicroDp)
        val smallText = theme.bodyTextSizeSp - 3f
        line(label, theme.linkText, smallText, 1, Typeface.DEFAULT, 0)
        line(summary.title, theme.bubbleText, theme.bodyTextSizeSp, if (summary.description.isBlank()) 2 else 1, Typeface.DEFAULT_BOLD, gap)
        line(summary.description, theme.weakText, smallText, 1, Typeface.DEFAULT, gap)
        contentDescription = listOf(label, summary.title, summary.description).filter(String::isNotBlank).joinToString("，")
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val mode = MeasureSpec.getMode(widthMeasureSpec)
        val size = MeasureSpec.getSize(widthMeasureSpec)
        val constrained = if (widthBudget > 0 && mode != MeasureSpec.EXACTLY && (mode == MeasureSpec.UNSPECIFIED || widthBudget < size)) {
            MeasureSpec.makeMeasureSpec(widthBudget, MeasureSpec.AT_MOST)
        } else widthMeasureSpec
        super.onMeasure(constrained, heightMeasureSpec)
    }
}
