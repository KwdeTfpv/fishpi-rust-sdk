/*
 * Copyright (c) 2024-2026 摸鱼派
 * Licensed under the MPL-2.0 License.
 */
package dev.fishpi.mobile.ui.bag

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.data.MemberMedal
import dev.fishpi.mobile.data.MemberProfiles
import dev.fishpi.mobile.data.PointBagItem
import dev.fishpi.mobile.domain.command.CommandKeyStore
import dev.fishpi.mobile.domain.points.rememberPointsController
import dev.fishpi.mobile.feature.profile.ProfileMedalImages
import dev.fishpi.mobile.feature.profile.presentation
import dev.fishpi.mobile.ui.me.MedalTile
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitCard
import dev.fishpi.mobile.ui.kit.KitDismissibleMessage
import dev.fishpi.mobile.ui.kit.KitErrorCard
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitPageCrossfade
import dev.fishpi.mobile.ui.kit.KitPageLoading
import dev.fishpi.mobile.ui.kit.KitSectionHeader
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.shell.HomeLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun BagRoute(handle: Long, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val controller = rememberPointsController(handle)
    val state by controller.state.collectAsStateWithLifecycle()
    var pendingUse by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(controller) { controller.load() }
    val usable = state.bag.filter { it.count > 0 && bagUsable(it.code) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keys = remember(handle) { CommandKeyStore(context, handle.toString(), "bag-command-keys") }
    var medals by remember { mutableStateOf<List<MemberMedal>>(emptyList()) }
    var medalsLoading by remember { mutableStateOf(true) }
    val medalImages = remember(handle) { ProfileMedalImages(handle, null) }
    var medalsError by remember { mutableStateOf<String?>(null) }
    var medalBusy by remember { mutableStateOf<String?>(null) }
    var medalMessage by remember { mutableStateOf<String?>(null) }
    fun loadMedals() {
        scope.launch {
            medalsLoading = true
            var lastError: String? = null
            var loaded = false
            for (attempt in 0..1) {
                try {
                    medals = MemberProfiles(handle).medals(null, 1).rows
                    medalsError = null
                    loaded = true
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e.message ?: "勋章读取失败。"
                    if (attempt == 0) delay(400)
                }
            }
            if (!loaded) medalsError = lastError
            medalsLoading = false
        }
    }
    fun toggleMedal(medal: MemberMedal) {
        val target = medal.displayed != true
        medalBusy = medal.id
        scope.launch {
            val parts = listOf("medal-display", medal.id, target.toString())
            val key = keys.key(parts)
            runCatching { MemberProfiles(handle).setMedalDisplayed(medal.id, target, key) }
                .onSuccess {
                    keys.clear(parts, key)
                    medals = medals.map { if (it.id == medal.id) it.copy(displayed = target) else it }
                    medalMessage = if (target) "已装上「${medal.name}」。" else "已卸下「${medal.name}」。"
                }
                .onFailure { medalMessage = it.message ?: "勋章状态未能更新。" }
            medalBusy = null
        }
    }
    LaunchedEffect(handle) { loadMedals() }
    val others = state.bag.filter { it.count > 0 && !bagUsable(it.code) && !bagStatus(it.code) }
    val statuses = state.bag.filter { bagStatus(it.code) }
    val orderedMedals = medals.sortedByDescending { it.displayed == true }
    Column(
        Modifier
            .fillMaxSize()
            .background(Kit.pageBackground)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        KitTopBar("背包", onBack = onBack)
        KitPageCrossfade(!state.loaded && state.error == null, "正在加载背包") {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
        ) {
            medalMessage?.let { text ->
                item(key = "medal-message") { KitDismissibleMessage(text, onClose = { medalMessage = null }) }
            }
            val message = state.message
            if (message != null) {
                item(key = "message") { KitDismissibleMessage(message, onClose = controller::clearMessage) }
            }
            val error = state.error
            if (error != null) {
                item(key = "error") { KitErrorCard("背包加载失败", error, onRetry = { controller.load(refresh = true) }) }
            }
            item(key = "usable") {
                Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    Text("可用物品", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                    if (usable.isEmpty()) {
                        Text("暂无可使用的物品。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                    } else {
                        usable.forEachIndexed { index, item ->
                            UsableItemRow(
                                item = item,
                                busy = state.busy,
                                onUse = { pendingUse = item.code },
                                showDivider = index != usable.lastIndex,
                            )
                        }
                    }
                }
            }
            if (others.isNotEmpty()) {
                item(key = "others") {
                    Text("其他物品", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                    Column {
                        others.forEachIndexed { index, item ->
                            TextLine(
                                label = "${bagLabel(item.code)} × ${item.count}",
                                detail = bagHint(item.code),
                                showDivider = index != others.lastIndex,
                            )
                        }
                    }
                }
            }
            if (statuses.isNotEmpty()) {
                item(key = "status") {
                    Text("状态", modifier = Modifier.padding(bottom = KitSpacing.xs), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                    Column {
                        statuses.forEachIndexed { index, item ->
                            StatusLine(item, showDivider = index != statuses.lastIndex)
                        }
                    }
                }
            }
            item(key = "medals") {
                Text("勋章", modifier = Modifier.padding(vertical = KitSpacing.xs), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                Column {
                    when {
                        medalsLoading -> Text("正在读取勋章…", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                        medalsError != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                medalsError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = Kit.colors.muted,
                                modifier = Modifier.weight(1f),
                            )
                            KitTextAction("重试", { loadMedals() }, compact = true)
                        }
                        medals.isEmpty() -> Text("还没有勋章。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                        else -> orderedMedals.forEachIndexed { index, medal ->
                            MedalRow(medal, medalImages, busy = medalBusy == medal.id, onToggle = { toggleMedal(medal) }, showDivider = index != orderedMedals.lastIndex)
                        }
                    }
                }
            }
        }
        }
    }
    pendingUse?.let { code ->
        KitDialog(
            onDismissRequest = { pendingUse = null },
            title = "使用${bagLabel(code)}？",
            actions = {
                KitTextAction("取消", onClick = { pendingUse = null }, compact = true)
                KitTextAction(
                    "使用",
                    onClick = {
                        pendingUse = null
                        controller.useBagItem(code)
                    },
                    enabled = !state.busy,
                    compact = true,
                )
            },
        ) { Text(bagConfirmText(code)) }
    }
}

@Composable
private fun UsableItemRow(item: PointBagItem, busy: Boolean, onUse: () -> Unit, showDivider: Boolean) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${bagLabel(item.code)} × ${item.count}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(bagHint(item.code), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        }
        KitTextAction(if (busy) "使用中…" else "使用", onClick = onUse, enabled = !busy)
    }
    if (showDivider) KitHairline()
}

@Composable
private fun TextLine(label: String, detail: String, showDivider: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
    }
    if (showDivider) KitHairline()
}

@Composable
private fun MedalRow(medal: MemberMedal, images: ProfileMedalImages, busy: Boolean, onToggle: () -> Unit, showDivider: Boolean) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MedalTile(medal.presentation(), images, fillWidth = false)
            Text(if (medal.displayed == true) "展示中" else "已隐藏", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        }
        KitTextAction(
            if (busy) "处理中…" else if (medal.displayed == true) "卸下" else "装上",
            onClick = onToggle,
            enabled = !busy,
            tint = if (medal.displayed == true) Kit.colors.muted else Kit.colors.accent,
        )
    }
    if (showDivider) KitHairline()
}

@Composable
private fun StatusLine(item: PointBagItem, showDivider: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        Text(
            bagStatusLabel(item.code),
            style = MaterialTheme.typography.bodyMedium,
            color = Kit.colors.muted,
            modifier = Modifier.weight(1f),
        )
        Text(item.count.toString(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
    if (showDivider) KitHairline()
}

private fun bagLabel(code: String): String = when (code) {
    "checkin1day" -> "免签卡(1天)"
    "checkin2days" -> "免签卡(2天)"
    "patchCheckinCard" -> "补签卡"
    "nameCard" -> "改名卡"
    else -> code
}

private fun bagHint(code: String): String = when (code) {
    "checkin1day" -> "使用后增加 1 天剩余免签天数"
    "checkin2days" -> "使用后增加 2 天剩余免签天数"
    "patchCheckinCard" -> "补签一个自然日，延续连续签到"
    "nameCard" -> "在积分明细的“修改昵称”里使用"
    else -> ""
}

private fun bagConfirmText(code: String): String = when (code) {
    "patchCheckinCard" -> "将消耗一张补签卡，补签一个自然日。"
    else -> "将消耗一张${bagLabel(code)}，使用后立即生效。"
}

private fun bagUsable(code: String): Boolean = code == "checkin1day" || code == "checkin2days" || code == "patchCheckinCard"

private fun bagStatus(code: String): Boolean = code == "patchStart" || code == "sysCheckinRemain"

private fun bagStatusLabel(code: String): String = when (code) {
    "patchStart" -> "补签记录起始日"
    "sysCheckinRemain" -> "剩余免签天数"
    else -> code
}


