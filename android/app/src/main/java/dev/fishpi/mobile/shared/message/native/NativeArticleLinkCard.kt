package dev.fishpi.mobile.shared.message.native

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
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
        orientation = HORIZONTAL
        isFocusable = true
        clipToOutline = true
        val density = resources.displayMetrics.density
        fun px(dp: Float) = (dp * density).roundToInt()
        background = GradientDrawable().apply {
            cornerRadius = theme.radiusBoxDp * density
            setColor(theme.linkCardFill)
            setStroke(maxOf(1, px(theme.borderWidthDp)), theme.linkCardBorder)
        }
        foreground = TypedValue().let { value ->
            if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)) context.getDrawable(value.resourceId) else null
        }
        minimumHeight = px(48f)
        addView(View(context).apply {
            setBackgroundColor(theme.accent)
        }, LayoutParams(px(3f), ViewGroup.LayoutParams.MATCH_PARENT))
        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(px(theme.spacingControlDp), px(theme.spacingItemDp), px(theme.spacingControlDp), px(theme.spacingItemDp))
        }
        addView(content, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fun TextView.tune(color: Int, size: Float, lines: Int, face: Typeface, topGap: Float, lineGap: Float = theme.spacingTightDp) {
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            maxLines = lines
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            typeface = face
            setLineSpacing(px(lineGap).toFloat(), 1f)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = px(topGap)
            }
        }
        val eyebrowText = SpannableStringBuilder("帖子").apply {
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(theme.accent), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            append(" · fishpi.cn")
            setSpan(ForegroundColorSpan(theme.weakText), "帖子".length, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        content.addView(TextView(context).apply {
            text = eyebrowText
            tune(theme.weakText, theme.microTextSizeSp, 1, Typeface.DEFAULT, 0f, 0f)
        })
        content.addView(TextView(context).apply {
            text = summary.title
            tune(theme.bubbleText, theme.cardHeadingTextSizeSp, 2, Typeface.DEFAULT_BOLD, theme.spacingMicroDp)
        })
        if (summary.description.isNotBlank()) {
            content.addView(TextView(context).apply {
                text = summary.description
                tune(theme.weakText, theme.cardBodyTextSizeSp, 2, Typeface.DEFAULT, theme.spacingMicroDp)
            })
        }
        contentDescription = listOf("帖子", summary.title, summary.description, "fishpi.cn")
            .filter(String::isNotBlank)
            .joinToString("，")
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
