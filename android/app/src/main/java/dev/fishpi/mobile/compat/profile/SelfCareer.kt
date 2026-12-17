package dev.fishpi.mobile.compat.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.data.CareerNative
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.accountData
import dev.fishpi.mobile.domain.session.safeIdentityError
import dev.fishpi.mobile.ui.components.FishPiAsyncImage
import dev.fishpi.mobile.ui.kit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date
import java.util.UUID

internal fun JSONObject.cfield(key: String) = if (isNull(key)) "" else optString(key)
internal fun JSONObject.crows(key: String) = if (isNull(key)) emptyList() else getJSONArray(key).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
private fun JSONObject.experience(key: String) = cfield(key).takeIf(String::isNotBlank)?.let { "$it 经验" }.orEmpty()
private fun List<String>.line() = filter(String::isNotBlank).joinToString(" · ")

private data class CareerRow(val text: String, val note: String = "", val avatar: String = "")
private data class GuideRow(val id: String, val triggers: List<String>, val rewards: String)

private fun JSONObject.guideRewards(): String {
    val array = optJSONArray("rewards") ?: return ""
    val items = (0 until array.length()).mapNotNull { index ->
        val reward = array.optJSONObject(index) ?: return@mapNotNull null
        when {
            reward.has("points") -> "${reward.optLong("points")} 积分"
            reward.optBoolean("medal") -> "勋章"
            else -> null
        }
    }
    return items.takeIf { it.isNotEmpty() }?.let { "奖励：${it.joinToString("、")}" }.orEmpty()
}

internal class SelfCareer(private val owner: Long, private val scope: CoroutineScope) {
    var me by mutableStateOf<JSONObject?>(null); private set
    var options by mutableStateOf(emptyList<JSONObject>()); private set
    var progress by mutableStateOf(emptyList<JSONObject>()); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var reconcile by mutableStateOf(false); private set
    val primary get() = me?.cfield("primary").orEmpty()
    val skipped get() = me?.cfield("onboarding") == "SKIPPED"

    private suspend fun fetch(call: () -> String) = withContext(Dispatchers.IO) { accountData(call()) }
    private suspend fun catalog() {
        val rows = mutableListOf<JSONObject>()
        var p = 1
        while (true) {
            val r = fetch { CareerNative.catalog(owner, p) }
            rows += r.crows("rows")
            if (!r.getBoolean("more")) break
            p++
        }
        options = rows.distinctBy { it.getString("id") }
    }
    private suspend fun overview() {
        val rows = mutableListOf<JSONObject>()
        var state: JSONObject? = null
        var p = 1
        while (true) {
            val r = fetch { CareerNative.overview(owner, p) }
            rows += r.crows("rows")
            state = r
            if (!r.getBoolean("more")) break
            p++
        }
        progress = rows.distinctBy { it.getString("id") }
        me = state
    }
    private fun load(op: suspend () -> Unit) {
        if (loading) return
        loading = true; error = null
        scope.launch {
            try { op() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = safeIdentityError(e, "读取职业信息失败。请刷新重试。") }
            finally { loading = false }
        }
    }
    fun refresh() = load { overview(); reconcile = false; catalog() }
    private fun change(call: (String) -> String) {
        if (reconcile || me == null || loading) return
        load {
            val key = UUID.randomUUID().toString()
            try { fetch { call(key) } } catch (e: Exception) {
                if (e is CancellationException) throw e
                val kind = (e as? AccountFailure)?.kind
                val status = (e as? AccountFailure)?.status
                val rejected = kind != null && (kind == "invalid" || kind == "expired" || kind == "api" && status in setOf<Int?>(400, 401, 403, 404, 422, 429))
                if (!rejected) {
                    reconcile = true; error = "操作结果尚未确认。请先刷新并核对当前职业设置，不要重复提交。"; return@load
                }
                error = safeIdentityError(e, "服务未接受此项职业设置。"); return@load
            }
            reconcile = true
            try { overview(); reconcile = false } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "设置已获回执，但最新状态未能读取。请刷新。"
            }
        }
    }
    fun select(id: String) = change { CareerNative.primary(owner, id, it) }
    fun skip() = change { CareerNative.skip(owner, it) }
    fun privacy(preset: String, modules: Map<String, String>) = change { CareerNative.privacy(owner, preset, JSONObject(modules).toString(), it) }
    suspend fun read(tab: String, id: String, p: Int) = fetch {
        when (tab) {
            "职业详情" -> CareerNative.detail(owner, id)
            "成长记录" -> CareerNative.records(owner, id, p)
            "职业排行" -> CareerNative.ranking(owner, id, p)
            "成长引导" -> CareerNative.guide(owner, id)
            else -> throw IllegalArgumentException()
        }
    }
}

@Composable
internal fun rememberCareer(owner: Long): SelfCareer {
    val scope = rememberCoroutineScope(); val model = remember(owner) { SelfCareer(owner, scope) }
    LaunchedEffect(model) { model.refresh() }; return model
}

private fun summary(model: SelfCareer): String {
    if (model.me == null) return if (model.error != null) "未能读取职业" else "正在读取职业…"
    val primary = model.primary
    if (primary.isBlank()) return if (model.options.isEmpty() && model.progress.isEmpty()) "暂无职业数据" else "尚未选择主职业"
    val p = model.progress.firstOrNull { it.cfield("id") == primary }
    val name = p?.cfield("name").orEmpty().ifBlank { model.options.firstOrNull { it.cfield("id") == primary }?.cfield("name").orEmpty() }.ifBlank { primary }
    return listOf(name, p?.cfield("level").orEmpty(), p?.experience("xp").orEmpty()).line()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CareerPage(model: SelfCareer, active: Boolean, close: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf("") }
    val back = { if (tab.isEmpty()) close() else tab = "" }
    BackHandler(active, back)
    val primary = model.primary
    val primaryState = model.me?.cfield("primaryState").orEmpty()
    val overviewHint = when {
        primary.isNotBlank() && primaryState == "RETIRED" -> "主职业已退休"
        primary.isNotBlank() && primaryState == "DELETED" -> "主职业已删除"
        primary.isBlank() && model.skipped -> "已暂缓选择主职业"
        primary.isBlank() -> "选择职业后可查看详情、成长记录与排行。"
        else -> ""
    }
    val available = (model.options + model.progress).distinctBy { it.cfield("id") }.filter { it.cfield("id").isNotBlank() }
    val primaryIcon = available.firstOrNull { it.cfield("id") == primary }?.cfield("icon").orEmpty()
    var selected by rememberSaveable(primary) { mutableStateOf(primary) }
    Column(Modifier.fillMaxSize()) {
        KitTopBar(tab.ifBlank { "我的职业" }, back)
        if (tab.isEmpty()) LazyColumn(contentPadding = PaddingValues(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
            item {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        if (primaryIcon.isNotBlank()) FishPiAsyncImage(primaryIcon, null, Modifier.size(30.dp), shape = MaterialTheme.shapes.small)
                        Text(summary(model).ifBlank { "暂未选择职业" }, style = MaterialTheme.typography.headlineSmall)
                    }
                    if (overviewHint.isNotBlank()) Text(overviewHint, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
                }
            }
            model.error?.let { item { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) { KitEmpty("读取失败", it, "重试", model::refresh) } } }
            if (available.isNotEmpty()) item {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    Text("查看职业", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        available.forEach { p ->
                            val id = p.cfield("id")
                            val icon = p.cfield("icon")
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (icon.isNotBlank()) FishPiAsyncImage(icon, null, Modifier.size(18.dp), shape = MaterialTheme.shapes.extraSmall)
                                KitChip(p.cfield("shortName").ifBlank { p.cfield("name") }.ifBlank { id }, selected == id, { selected = id })
                            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    val entries = listOf("职业详情" to KitIcons.WorkOutline, "成长记录" to KitIcons.Article, "职业排行" to KitIcons.Group, "成长引导" to KitIcons.Info, "职业设置" to KitIcons.Settings)
                    entries.forEachIndexed { index, (entry, icon) ->
                        val enabled = entry in listOf("职业排行", "成长引导", "职业设置") || selected.isNotBlank()
                        KitActionRow(icon, entry, if (enabled) null else "先选择职业", { tab = entry }, enabled = enabled, showDivider = index < entries.lastIndex)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    KitIconAction(KitIcons.Refresh, "刷新职业信息", model::refresh, enabled = !model.loading)
                }
            }
        } else if (tab == "职业设置") CareerSettings(model)
        else if (tab == "成长引导") CareerGuide(model)
        else key(tab, selected) { CareerRead(model, tab, selected) }
    }
}

@Composable
private fun CareerRead(model: SelfCareer, tab: String, id: String) {
    var rows by remember { mutableStateOf(emptyList<CareerRow>()) }
    var levels by remember { mutableStateOf(emptyMap<String, String>()) }
    var page by remember { mutableIntStateOf(1) }
    var more by remember { mutableStateOf(false) }
    var request by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(model, request) {
        busy = true; error = null
        if (id.isBlank()) { rows = emptyList(); more = false; busy = false; return@LaunchedEffect }
        try {
            val r = model.read(tab, id, page)
            if (tab == "成长记录" && levels.isEmpty()) {
                levels = try {
                    val detail = model.read("职业详情", id, 1)
                    buildMap {
                        detail.crows("levels").forEach {
                            val code = it.cfield("code")
                            val label = it.cfield("label")
                            if (code.isNotBlank() && label.isNotBlank()) put(code, label)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyMap()
                }
            }
            val fresh = when (tab) {
                "职业详情" -> buildList {
                    add(CareerRow(listOf(r.cfield("name"), r.cfield("level"), r.experience("xp")).line()))
                    add(CareerRow("排名 #—"))
                    r.crows("levels").forEach {
                        add(
                            CareerRow(
                                listOf(it.cfield("label"), it.experience("required")).line(),
                                listOf(it.cfield("description"), it.cfield("achievement"), if (it.optBoolean("top")) "已达顶级" else "").line(),
                            ),
                        )
                    }
                    r.crows("contributions").forEach { add(CareerRow(listOf(it.cfield("action"), it.experience("xp")).line())) }
                }
                "成长记录" -> r.crows("rows").map { row ->
                    fun level(code: String): String = code.trim().takeIf(String::isNotBlank)?.let { levels[it]?.takeIf(String::isNotBlank) ?: fallbackLevelLabel(it) }.orEmpty()
                    val transition = levelTransition(level(row.cfield("before")), level(row.cfield("after")))
                    val experience = if (row.has("beforeXp") && row.has("afterXp")) "经验 ${row.optLong("beforeXp")} → ${row.optLong("afterXp")}" else ""
                    CareerRow(
                        listOf(row.cfield("action"), row.experience("delta"), row.optLong("at").takeIf { it > 0 }?.let { DateFormat.getDateTimeInstance().format(Date(it)) }.orEmpty()).line(),
                        listOf(transition, experience).line(),
                    )
                }
                else -> r.crows("rows").map { row ->
                    CareerRow(
                        listOf(row.cfield("rank").takeIf(String::isNotBlank)?.let { n -> "#$n" }.orEmpty(), row.cfield("nickname").ifBlank { row.cfield("username") }, row.cfield("profession").ifBlank { row.cfield("professionCode") }, row.cfield("level"), row.experience("xp")).line(),
                        avatar = row.cfield("avatar"),
                    )
                }
            }.filter { it.text.isNotBlank() }
            rows = if (page == 1) fresh else rows + fresh
            more = r.optBoolean("more", false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "读取失败"
        } finally {
            busy = false
        }
    }
    LazyColumn(contentPadding = PaddingValues(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
        if (rows.isNotEmpty()) item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                rows.forEachIndexed { index, row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = KitSpacing.sm), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        if (row.avatar.isNotBlank()) FishPiAsyncImage(row.avatar, null, Modifier.size(24.dp), shape = CircleShape)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(row.text, style = MaterialTheme.typography.bodyMedium)
                            if (row.note.isNotBlank()) Text(row.note, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                        }
                    }
                    if (index < rows.lastIndex) KitHairline()
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                when {
                    busy -> Text("正在读取…", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
                    error != null -> KitEmpty("读取失败", error, "重试", { request++ })
                    rows.isEmpty() -> KitEmpty("暂无${tab}数据")
                    more -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        KitTextAction("加载更多记录", { page++; request++ }, enabled = !busy, compact = true)
                    }
                    else -> Text("已加载全部记录", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                }
            }
        }
    }
}

@Composable
private fun CareerGuide(model: SelfCareer) {
    val available = (model.options + model.progress).distinctBy { it.cfield("id") }.filter { it.cfield("id").isNotBlank() }
    val ids = available.map { it.cfield("id") }
    var guides by remember { mutableStateOf(emptyList<GuideRow>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(model, attempt, ids) {
        error = null
        try {
            guides = ids.mapNotNull { id ->
                val r = model.read("成长引导", id, 1)
                val triggers = r.optJSONArray("triggers")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) } }.orEmpty()
                if (triggers.isEmpty()) null else GuideRow(id, triggers, r.guideRewards())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "读取失败"
        }
    }
    LazyColumn(contentPadding = PaddingValues(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                val failure = error ?: model.error
                if (failure != null) KitEmpty("成长引导未能加载", failure, "刷新", { attempt++; model.refresh() })
                else if (guides.isEmpty()) KitEmpty("暂无成长引导")
                else {
                    Text("成长引导", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                    guides.forEachIndexed { index, guide ->
                        Column(Modifier.fillMaxWidth().padding(vertical = KitSpacing.sm), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(available.firstOrNull { it.cfield("id") == guide.id }?.cfield("name").orEmpty().ifBlank { guide.id }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(guide.triggers.joinToString("、"), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                            if (guide.rewards.isNotBlank()) Text(guide.rewards, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                        }
                        if (index < guides.lastIndex) KitHairline()
                    }
                }
            }
        }
        if (model.primary.isBlank() && model.me != null) item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { KitTextAction(if (model.skipped) "已暂缓引导" else "暂不选择职业", model::skip, enabled = !model.skipped, compact = true) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CareerSettings(model: SelfCareer) {
    val options = model.options.map { it.cfield("id") to it.cfield("name").ifBlank { it.cfield("id") } }.filter { it.first.isNotBlank() }
    val current = model.me?.cfield("preset").orEmpty()
    val presets = listOf("ALL_PUBLIC" to "全部公开", "LEVEL_ONLY" to "仅公开等级", "PRIMARY_ONLY" to "仅公开主职业", "SELF_ONLY" to "仅自己可见", "FULLY_HIDDEN" to "完全隐藏", "CUSTOM" to "自定义")
    val names = mapOf("primaryProfession" to "主职业", "allProfessions" to "全部职业", "experience" to "经验", "rarity" to "排名稀有度", "majorContributions" to "主要贡献", "contributionStats" to "贡献统计", "activityFeed" to "职业动态", "levelHistory" to "等级历史", "rewards" to "等级奖励", "ranking" to "排行信息")
    val levels = mapOf("PUBLIC" to "公开", "LOGGED_IN" to "登录可见", "SELF" to "仅自己", "HIDDEN" to "隐藏")
    val actual = model.me?.optJSONObject("visibility")
    val initial = remember(actual) { names.keys.associateWith { actual?.cfield(it).orEmpty() } }
    var modules by remember(initial) { mutableStateOf(initial) }
    var id by remember(model.primary) { mutableStateOf(model.primary) }
    var preset by remember(current) { mutableStateOf(current) }
    LazyColumn(contentPadding = PaddingValues(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        if (model.loading) item { Text("正在同步职业信息…") }
        model.error?.let { item { KitEmpty("同步失败", it, "重试", model::refresh) } }
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                Text("主职业", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                if (options.isEmpty()) Text("暂无可选择职业", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    options.forEach { (v, name) -> KitChip(name, id == v, { id = v }, enabled = !model.loading) }
                }
                KitButton("保存主职业", { model.select(id) }, Modifier.fillMaxWidth(), enabled = !model.loading && !model.reconcile && id != model.primary && options.any { it.first == id })
            }
        }
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                Text("职业隐私", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                if (current == "CUSTOM") Text("当前使用自定义可见性。选择并保存预设才会更改。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                    presets.forEach { (v, name) -> KitChip(name, preset == v, { preset = v }, enabled = !model.loading) }
                }
                if (preset == "CUSTOM") names.forEach { (k, label) ->
                    var showing by remember { mutableStateOf(false) }
                    Box(Modifier.fillMaxWidth()) {
                        KitSurface(
                            onClick = { showing = true },
                            enabled = !model.loading,
                            shape = MaterialTheme.shapes.medium,
                            color = Kit.colors.soft,
                            contentColor = Kit.colors.text,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = KitSpacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                Text(levels[modules[k]] ?: "请选择", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.accent)
                                Icon(KitIcons.KeyboardArrowDown, contentDescription = null, tint = Kit.colors.muted, modifier = Modifier.size(18.dp))
                            }
                        }
                        KitDropdownMenu(showing, { showing = false }) {
                            levels.forEach { (v, title) -> KitDropdownItem(title, { modules = modules + (k to v); showing = false }) }
                        }
                    }
                }
                KitButton(
                    "保存隐私设置",
                    { model.privacy(preset, modules) },
                    enabled = model.me != null && !model.loading && !model.reconcile && (preset != current || preset == "CUSTOM" && modules != initial) && presets.any { it.first == preset } && (preset != "CUSTOM" || modules.values.all { it in levels }),
                )
            }
        }
    }
}


