package dev.fishpi.mobile.domain.article

import android.util.LruCache
import androidx.compose.runtime.staticCompositionLocalOf
import dev.fishpi.mobile.utils.WhitespaceRegex
import dev.fishpi.mobile.utils.toMeasuredMessageText

internal data class ArticleLinkSummary(val title: String, val description: String)

internal class ArticleLinkSummaries {
    private val entries = LruCache<String, ArticleLinkSummary>(256)

    fun find(id: String): ArticleLinkSummary? = entries.get(id)

    fun forget(id: String) { entries.remove(id) }

    fun record(id: String, title: String, description: String) {
        if (id.isBlank()) return
        val label = title.toMeasuredMessageText().replace(WhitespaceRegex, " ").trim().take(160)
        val excerpt = description.take(1024).toMeasuredMessageText().replace(WhitespaceRegex, " ").trim().take(180)
        if (label.isEmpty() && excerpt.isEmpty()) return
        val previous = entries.get(id)
        entries.put(id, ArticleLinkSummary(label.ifEmpty { previous?.title.orEmpty() }, excerpt.ifEmpty { previous?.description.orEmpty() }))
    }
}

internal val LocalArticleLinkSummaries = staticCompositionLocalOf<ArticleLinkSummaries?> { null }
