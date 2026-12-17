package dev.fishpi.mobile.compat.profile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.data.CareerNative
import dev.fishpi.mobile.data.account.accountData
import dev.fishpi.mobile.domain.session.safeIdentityError
import dev.fishpi.mobile.ui.components.FishPiAsyncImage
import dev.fishpi.mobile.ui.kit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun PublicProfession(handle: Long, user: String, own: Boolean) {
    var attempt by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var sections by remember { mutableStateOf(emptyList<Pair<String, List<String>>>()) }
    var primaryIcon by remember { mutableStateOf("") }
    var expanded by remember(sections) { mutableStateOf(false) }
    LaunchedEffect(handle, user, own, attempt) {
        loading = true
        error = null
        try {
            val data = withContext(Dispatchers.IO) { accountData(CareerNative.publicProfile(handle, user)) }
            val ladders = if (own) withContext(Dispatchers.IO) { ownLadders(handle, data) } else emptyMap()
            sections = publicModules(data, ladders)
            primaryIcon = data.optJSONObject("primary")?.let { if (it.isNull("icon")) "" else it.optString("icon") }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = safeIdentityError(e, "读取失败")
        } finally {
            loading = false
        }
    }
    if (sections.isNotEmpty() || loading || error != null) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            KitSectionHeader("公开职业")
            when {
                loading -> Unit
                error != null -> KitEmpty("读取失败", error, "重试", { attempt++ })
                else -> {
                    val modules = sections.toMap()
                    val primary = professionEntries(modules["主职业"].orEmpty()).firstOrNull()
                    val professions = professionEntries(modules["全部职业"].orEmpty())
                    val contributions = professionEntries(modules["主要贡献"].orEmpty())
                    val stats = professionEntries(modules["贡献统计"].orEmpty())
                    val activity = professionEntries(modules["职业动态"].orEmpty())
                    val ranking = professionEntries(modules["职业排行"].orEmpty())
                    val levelHistory = professionEntries(modules["等级历史"].orEmpty())
                    val rewards = professionEntries(modules["等级奖励"].orEmpty())
                    val activityTotal = activity.mapNotNull { it.experience }.sum()
                    val hasMore = professions.size > 3 || contributions.size > 2 || stats.size > 2 || activity.size > 3 || levelHistory.isNotEmpty() || rewards.isNotEmpty()
                    if (primary == null && professions.isEmpty() && ranking.isEmpty()) {
                        Text("暂无公开职业", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
                    } else {
                        primary?.let { entry ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                                if (primaryIcon.isNotBlank()) FishPiAsyncImage(primaryIcon, null, Modifier.size(50.dp), shape = MaterialTheme.shapes.medium)
                                else KitIconTile(KitIcons.WorkOutline, Kit.colors.accent, size = 50.dp, filled = true)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(entry.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.detail.ifBlank { "职业等级未公开" }, style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                entry.experience?.let { KitBadge("$it 经验", Kit.colors.accent, filled = true) }
                            }
                        }
                        if (professions.isNotEmpty()) {
                            KitHairline()
                            Text("职业", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, fontWeight = FontWeight.SemiBold)
                            professions.take(if (expanded) professions.size else 3).forEach { ProfessionLine(it, showDetail = true) }
                            if (!expanded && professions.size > 3) Text("另有 ${professions.size - 3} 个职业", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
                        }
                        if (contributions.isNotEmpty()) {
                            KitHairline()
                            Text("主要贡献", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, fontWeight = FontWeight.SemiBold)
                            contributions.take(if (expanded) contributions.size else 2).forEach { ProfessionLine(it) }
                        }
                        if (stats.isNotEmpty()) {
                            KitHairline()
                            Text("贡献统计", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, fontWeight = FontWeight.SemiBold)
                            stats.take(if (expanded) stats.size else 2).forEach { ProfessionLine(it, showDetail = true) }
                        }
                        if (ranking.isNotEmpty()) {
                            KitHairline()
                            Text("职业排行", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, fontWeight = FontWeight.SemiBold)
                            ranking.take(if (expanded) ranking.size else 1).forEach { ProfessionLine(it, showDetail = true) }
                        }
                        if (activity.isNotEmpty()) {
                            KitHairline()
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("职业动态", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, fontWeight = FontWeight.SemiBold)
                                KitBadge("${activity.size} 条", Kit.colors.muted)
                                Spacer(Modifier.width(KitSpacing.xs))
                                KitBadge(if (activityTotal >= 0) "+$activityTotal 经验" else "$activityTotal 经验", if (activityTotal >= 0) Kit.colors.success else Kit.colors.danger, filled = true)
                            }
                            if (expanded) {
                                activity.forEach { ProfessionLine(it, showDetail = true) }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                                    activity.take(3).forEach { KitBadge(it.title, Kit.colors.muted) }
                                }
                            }
                        }
                        if (expanded && levelHistory.isNotEmpty()) {
                            KitHairline()
                            Text("等级历史", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, fontWeight = FontWeight.SemiBold)
                            levelHistory.forEach { ProfessionLine(it, showDetail = true) }
                        }
                        if (expanded && rewards.isNotEmpty()) {
                            KitHairline()
                            Text("等级奖励", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, fontWeight = FontWeight.SemiBold)
                            rewards.forEach { ProfessionLine(it, showDetail = true) }
                        }
                        if (hasMore) {
                            KitTextAction(if (expanded) "收起职业档案" else "完整职业档案", { expanded = !expanded }, compact = true)
                        }
                    }
                }
            }
        }
    }
}

private data class ProfessionEntry(val title: String, val detail: String, val experience: Int?)

private fun professionEntries(values: List<String>): List<ProfessionEntry> = values.mapNotNull { line ->
    val parts = line.split(" · ").map(String::trim).filter(String::isNotEmpty)
    if (parts.isEmpty()) return@mapNotNull null
    val experiencePart = parts.lastOrNull { it.contains("经验") }
    val experience = experiencePart?.let { Regex("-?\\d+").find(it)?.value?.toIntOrNull() }
    val rest = parts.filterNot { it == experiencePart }
    ProfessionEntry(rest.firstOrNull().orEmpty(), rest.drop(1).joinToString(" · "), experience)
}

@Composable
private fun ProfessionLine(entry: ProfessionEntry, showDetail: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        Text(entry.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (showDetail && entry.detail.isNotBlank()) Text(entry.detail, style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        entry.experience?.let {
            Text(if (it > 0) "+$it" else "$it", style = MaterialTheme.typography.labelSmall, color = if (it >= 0) Kit.colors.success else Kit.colors.danger, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key)

internal fun fallbackLevelLabel(code: String): String {
    val value = code.trim()
    if (value.isEmpty()) return ""
    val number = Regex("(?i)^(?:stage|level|lv|l)-?(\\d+)$").matchEntire(value)?.groupValues?.getOrNull(1)
    return if (number != null) "等级 $number" else "等级"
}

internal fun levelTransition(before: String, after: String): String = when {
    before.isNotBlank() && after.isNotBlank() -> if (before == after && before == "等级") "等级变更" else "$before → $after"
    before.isNotBlank() -> before
    after.isNotBlank() -> after
    else -> ""
}

private fun levelKey(professionId: String, code: String) = "$professionId\u0000$code"

private fun publicTime(at: Long): String =
    if (at > 0) SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(at)) else ""

private suspend fun ownLadders(handle: Long, data: JSONObject): Map<String, Map<String, String>> = coroutineScope {
    val ids = buildSet {
        listOf("history", "rewards").forEach { key ->
            data.optJSONArray(key)?.let { array ->
                for (index in 0 until array.length()) {
                    array.optJSONObject(index)?.text("id")?.takeIf(String::isNotBlank)?.let { add(it) }
                }
            }
        }
    }
    ids.map { id ->
        async(Dispatchers.IO) {
            try {
                id to accountData(CareerNative.detail(handle, id))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }.awaitAll().mapNotNull { pair ->
        val (id, detail) = pair ?: return@mapNotNull null
        val levels = buildMap {
            detail.optJSONArray("levels")?.let { array ->
                for (index in 0 until array.length()) {
                    val level = array.optJSONObject(index) ?: continue
                    val code = level.text("code")
                    val label = level.text("label")
                    if (code.isNotBlank() && label.isNotBlank()) put(code, label)
                }
            }
        }
        if (levels.isEmpty()) null else id to levels
    }.toMap()
}

private fun publicModules(data: JSONObject, ladders: Map<String, Map<String, String>>): List<Pair<String, List<String>>> {
    val professionNames = buildMap {
        fun putProfession(profession: JSONObject?) {
            val id = profession?.text("id").orEmpty()
            val name = profession?.text("name").orEmpty()
            if (id.isNotBlank() && name.isNotBlank()) put(id, name)
        }
        putProfession(data.optJSONObject("primary"))
        data.optJSONArray("professions")?.let { array ->
            for (index in 0 until array.length()) putProfession(array.optJSONObject(index))
        }
    }
    val currentLevels = buildMap {
        fun putLevel(profession: JSONObject?) {
            val id = profession?.text("id").orEmpty()
            val code = profession?.text("levelCode").orEmpty()
            val name = profession?.text("level").orEmpty()
            if (id.isNotBlank() && code.isNotBlank() && name.isNotBlank()) put(levelKey(id, code), name)
        }
        putLevel(data.optJSONObject("primary"))
        data.optJSONArray("professions")?.let { array ->
            for (index in 0 until array.length()) putLevel(array.optJSONObject(index))
        }
    }
    fun levelName(id: String, code: String): String {
        val value = code.trim()
        if (value.isEmpty()) return ""
        return ladders[id]?.get(value)?.takeIf(String::isNotBlank)
            ?: currentLevels[levelKey(id, value)]?.takeIf(String::isNotBlank)
            ?: fallbackLevelLabel(value)
    }
    fun JSONObject.format(vararg keys: String) = keys.mapNotNull { k ->
        val value = when (k) {
            "action", "sourceLabel" -> text("source").ifBlank { text("action") }.ifBlank { professionNames[text("id")].orEmpty() }.ifBlank { "职业贡献" }
            "name" -> text("name").ifBlank { professionNames[text("id")].orEmpty() }
            else -> text(k)
        }
        value.takeIf(String::isNotBlank)?.let { v ->
            when (k) {
                "xp", "delta" -> "$v 经验"
                "rank" -> "#$v"
                "count" -> "$v 次"
                else -> v
            }
        }
    }.joinToString(" · ")
    return buildList {
        data.optJSONObject("primary")?.format("name", "level", "xp")?.takeIf(String::isNotBlank)?.let { add("主职业" to listOf(it)) }
        fun group(key: String, title: String, vararg fields: String) {
            val array = data.optJSONArray(key) ?: return
            val entries = (0 until array.length()).mapNotNull { array.optJSONObject(it)?.format(*fields)?.takeIf(String::isNotBlank) }
            if (entries.isNotEmpty()) add(title to entries)
        }
        group("professions", "全部职业", "name", "level", "xp")
        group("contributions", "主要贡献", "action", "xp")
        group("stats", "贡献统计", "action", "count", "xp")
        group("activity", "职业动态", "sourceLabel", "delta")
        data.optJSONArray("history")?.let { array ->
            val entries = (0 until array.length()).mapNotNull { index ->
                val row = array.optJSONObject(index) ?: return@mapNotNull null
                val id = row.text("id")
                val before = levelName(id, row.text("before"))
                val after = levelName(id, row.text("after"))
                val change = levelTransition(before, after)
                if (change.isBlank()) return@mapNotNull null
                listOf(change, professionNames[id].orEmpty(), publicTime(row.optLong("at")))
                    .filter(String::isNotBlank)
                    .joinToString(" · ")
            }
            if (entries.isNotEmpty()) add("等级历史" to entries)
        }
        data.optJSONArray("rewards")?.let { array ->
            val entries = (0 until array.length()).mapNotNull { index ->
                val row = array.optJSONObject(index) ?: return@mapNotNull null
                val id = row.text("id")
                val level = levelName(id, row.text("level"))
                val type = row.text("type").ifBlank { "等级" }
                val title = listOf(level, "${type}奖励").filter(String::isNotBlank).joinToString(" ")
                val detail = listOf(professionNames[id].orEmpty(), row.text("status"), publicTime(row.optLong("at")))
                    .filter(String::isNotBlank)
                    .joinToString(" · ")
                listOf(title, detail).filter(String::isNotBlank).joinToString(" · ")
            }
            if (entries.isNotEmpty()) add("等级奖励" to entries)
        }
        group("ranking", "职业排行", "rank", "name", "level")
    }
}

