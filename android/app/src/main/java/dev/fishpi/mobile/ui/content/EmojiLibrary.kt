package dev.fishpi.mobile.ui.content

import dev.fishpi.mobile.ui.kit.KitSurface

import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.ImageLoader
import coil3.compose.AsyncImage
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.shared.content.safeWebSource
import dev.fishpi.mobile.compat.content.rememberLibraryController
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.components.FishPiFullScreenDialog
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitActionRow
import dev.fishpi.mobile.ui.kit.KitChip
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitDropdownItem
import dev.fishpi.mobile.ui.kit.KitDropdownMenu
import dev.fishpi.mobile.ui.kit.KitTextField
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitTopBar
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt
import dev.fishpi.mobile.ui.kit.KitSkeletonList

internal enum class EditEmoji(val label: String) { Create("新建分组"), Label("重命名分组"), DeleteGroup("删除分组"), Add("添加表情链接"), Rename("重命名表情"), Remove("移除表情"), Copy("添加到其他分组") }

private data class OrderRow(val id: String, val label: String, val thumb: String?)

private val OrderRowHeight = 64.dp

@Composable
internal fun EmojiLibrary(handle: Long, onDismiss: () -> Unit) {
    val state = rememberLibraryController(handle)
    val loader = rememberFishPiImageLoader()
    var item by remember(state) { mutableStateOf<EmojiChoice?>(null) }
    var action by remember(state) { mutableStateOf<EditEmoji?>(null) }
    var value by remember(action) { mutableStateOf(when (action) { EditEmoji.Label -> state.selectedGroup?.name.orEmpty(); EditEmoji.Rename -> item?.name.orEmpty(); else -> "" }) }
    var group by remember(action) { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var ordering by remember(state) { mutableStateOf(false) }
    var groupOrdering by remember(state) { mutableStateOf(false) }
    val itemRows = remember(state.items) {
        mutableStateListOf<OrderRow>().apply { addAll(state.items.map { OrderRow(it.id, it.name.ifBlank { "未命名表情" }, it.url.ifBlank { null }) }) }
    }
    val itemOrigin = remember(state.items) { state.items.map { it.id } }
    val itemChanged = itemRows.map { it.id } != itemOrigin
    val movableGroups = remember(state.groups) { state.groups.filterNot { it.isDefault } }
    val groupRows = remember(movableGroups) {
        mutableStateListOf<OrderRow>().apply { addAll(movableGroups.map { OrderRow(it.id, it.name.ifBlank { "未命名分组" }, null) }) }
    }
    val groupOrigin = remember(movableGroups) { movableGroups.map { it.id } }
    val groupChanged = groupRows.map { it.id } != groupOrigin
    val editing = ordering || groupOrdering
    val editable = !state.loading && !state.busy && !editing
    LaunchedEffect(state) { state.refresh() }
    LaunchedEffect(state.message) { state.consumeMessage()?.let { FishPiNotifier.success(it) } }
    FishPiFullScreenDialog(onDismissRequest = { if (!state.busy && !editing) onDismiss() }) {
        KitSurface(Modifier.fillMaxSize(), color = Kit.colors.bg, contentColor = Kit.colors.onBg) {
            when {
                ordering -> Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    KitTopBar("表情排序", onBack = { ordering = false }) {
                        KitTextAction("保存", { state.saveItemOrder(itemRows.map { it.id }) { ordering = false } }, enabled = itemChanged && !state.busy)
                    }
                    Text("长按表情拖动到新位置，完成后保存", Modifier.padding(horizontal = Kit.sizes.page, vertical = KitSpacing.xs), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                    PanelOrderGrid(itemRows, loader, state.busy)
                }
                groupOrdering -> OrderPage("分组排序", "长按分组上下拖动调整顺序，完成后保存", groupRows, null, state.busy, groupChanged,
                    onSave = { state.saveGroupOrder(groupRows.map { it.id }) { groupOrdering = false } },
                    onCancel = { groupOrdering = false },
                )
                else -> Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    KitTopBar("收藏表情", onBack = onDismiss) {
                        KitTextAction("排序", { ordering = true }, enabled = editable && state.items.size > 1)
                        KitIconAction(KitIcons.Add, "添加表情", onClick = { action = EditEmoji.Add }, enabled = editable && state.selectedGroupId.isNotEmpty())
                        Box {
                            KitIconAction(KitIcons.MoreHoriz, "更多", onClick = { menu = true }, enabled = editable)
                            KitDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                KitDropdownItem("新建分组", onClick = { menu = false; action = EditEmoji.Create }, enabled = editable)
                                if (state.canEditSelectedGroup) {
                                    KitDropdownItem("重命名分组", onClick = { menu = false; action = EditEmoji.Label }, enabled = editable)
                                    KitDropdownItem("分组排序", onClick = { menu = false; groupOrdering = true }, enabled = editable && movableGroups.size > 1)
                                    KitDropdownItem("删除分组", onClick = { menu = false; action = EditEmoji.DeleteGroup }, enabled = editable)
                                }
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                        if (!editable) KitSkeletonList(rows = 2, avatar = false)
                        state.error?.let { error -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(error, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                            KitTextAction("刷新", { if (state.selectedGroupId.isEmpty()) state.refresh() else state.select(state.selectedGroupId) }, compact = true)
                        } }

                        if (editable && state.items.isEmpty()) Text(if (state.groups.isEmpty()) "尚无表情分组，可新建分组" else "这个分组还没有表情，可添加链接", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                            items(state.groups, key = { it.id }) { g -> KitChip(g.name.ifBlank { "全部" }, state.selectedGroupId == g.id, { state.select(g.id) }, enabled = !state.busy) }
                        }
                        KitHairline()
                        LazyVerticalGrid(columns = GridCells.Adaptive(KitSpacing.touch * 1.7f), modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = KitSpacing.sm), horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                            items(state.items) { e -> KitSurface(onClick = { item = e }, enabled = editable, shape = RoundedCornerShape(12.dp), color = Color.Transparent, border = BorderStroke(1.dp, Kit.colors.outline)) {
                                Box(Modifier.fillMaxWidth().aspectRatio(1f).padding(KitSpacing.sm), contentAlignment = Alignment.Center) {
                                    AsyncImage(model = safeWebSource(e.url), contentDescription = e.name.ifBlank { "收藏表情" }, imageLoader = loader, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                                }
                            } }
                        }
                    }
                }
            }
        }
    }
    val selected = item
    if (selected != null && action == null) KitDialog(onDismissRequest = { item = null }, title = selected.name.ifBlank { "表情操作" }, dismissLabel = "关闭", onConfirm = { item = null }) {
        Column {
            KitActionRow(KitIcons.Edit, "重命名", onClick = { action = EditEmoji.Rename })
            KitActionRow(KitIcons.ContentCopy, "添加到其他分组", onClick = { action = EditEmoji.Copy }, enabled = state.groups.any { it.id != state.selectedGroupId })
            KitActionRow(KitIcons.Delete, "移除表情", onClick = { action = EditEmoji.Remove }, danger = true, showDivider = false)
        }
    }
    val edit = action ?: return
    val close = { action = null; item = null }
    val valid = when (edit) { EditEmoji.Add -> safeWebSource(value) != null; EditEmoji.Copy -> group.isNotBlank(); EditEmoji.Create, EditEmoji.Label -> value.isNotBlank(); else -> true }
    val removal = remember(edit, selected) { state.selectedGroup.takeIf { edit == EditEmoji.Remove } }
    val confirm = when (removal?.isDefault) {
        true -> "从所有分组移除"
        false -> "仅从此组移除"
        null -> "确定"
    }
    KitDialog(onDismissRequest = { if (!state.busy) close() }, title = edit.label, confirmLabel = confirm,
        confirmEnabled = valid && editable && (edit != EditEmoji.Remove || removal != null && removal == state.selectedGroup),
        onConfirm = { state.apply(edit, selected, value, group, removal, close) }) {
        Column { state.error?.let { Text(it, color = Kit.colors.danger) }; when (edit) {
            EditEmoji.DeleteGroup -> Text("删除「${state.selectedGroup?.name.orEmpty()}」？此操作不可撤销。")
            EditEmoji.Remove -> {
                val name = selected?.name.orEmpty().ifBlank { "此表情" }
                Text(when {
                    removal == null || removal != state.selectedGroup -> "分组已变化，请关闭后重新选择。"
                    removal.isDefault -> "从「全部」移除「$name」？所有自定义分组中的这个表情也会一并移除。"
                    else -> "仅从「${removal.name}」移除「$name」？其他分组不受影响。"
                })
            }
            EditEmoji.Copy -> androidx.compose.foundation.lazy.LazyColumn { items(state.groups.filterNot { it.id == state.selectedGroupId }) { g -> KitChip(g.name.ifBlank { "全部" }, group == g.id, { group = g.id }) } }
            else -> KitTextField(value = value, onValueChange = { value = it }, singleLine = true, label = if (edit == EditEmoji.Add) "图片网址（HTTP / HTTPS）" else "名称")
        } }
    }
}

@Composable
private fun ColumnScope.PanelOrderGrid(rows: SnapshotStateList<OrderRow>, loader: ImageLoader, busy: Boolean) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scroll = rememberScrollState()
    var dragging by remember { mutableStateOf<String?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var drag by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(horizontal = Kit.sizes.page)) {
        val gap = KitSpacing.sm
        val columns = maxOf(1, ((maxWidth + gap) / (KitSpacing.touch * 1.7f + gap)).toInt())
        val cell = (maxWidth - gap * (columns - 1)) / columns
        val cellPx = with(density) { cell.toPx() }
        val stepPx = cellPx + with(density) { gap.toPx() }
        val viewportPx = with(density) { maxHeight.toPx() }
        val rowCount = (rows.size + columns - 1) / columns
        LaunchedEffect(dragging) {
            val id = dragging ?: return@LaunchedEffect
            if (id.isEmpty()) return@LaunchedEffect
            while (isActive) {
                val top = origin.y + drag.y
                val bottom = top + cellPx
                val viewTop = scroll.value.toFloat()
                if (top < viewTop + cellPx * 0.6f) {
                    val before = scroll.value
                    scroll.scrollBy(-12f)
                    drag += Offset(0f, (scroll.value - before).toFloat())
                } else if (bottom > viewTop + viewportPx - cellPx * 0.6f) {
                    val before = scroll.value
                    scroll.scrollBy(12f)
                    drag += Offset(0f, (scroll.value - before).toFloat())
                }
                withFrameNanos { }
            }
        }
        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().height(with(density) { (stepPx * rowCount - stepPx + cellPx).toDp() })) {
                rows.forEachIndexed { index, row ->
                    key(row.id) {
                        val slot = Offset((index % columns) * stepPx, (index / columns) * stepPx)
                        val active = dragging == row.id
                        val settled by animateOffsetAsState(slot, if (active) snap() else spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), label = "slot")
                        val position = if (active) origin + drag else settled
                        Box(
                            Modifier
                                .offset { IntOffset(position.x.roundToInt(), position.y.roundToInt()) }
                                .size(cell)
                                .zIndex(if (active) 1f else 0f)
                                .graphicsLayer { if (active) { scaleX = 1.06f; scaleY = 1.06f } }
                                .pointerInput(row.id, busy, rows.size) {
                                    if (busy) return@pointerInput
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            val at = rows.indexOfFirst { it.id == row.id }
                                            if (at >= 0) {
                                                origin = Offset((at % columns) * stepPx, (at / columns) * stepPx)
                                                drag = Offset.Zero
                                                dragging = row.id
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                        },
                                        onDragEnd = { dragging = null; drag = Offset.Zero },
                                        onDragCancel = { dragging = null; drag = Offset.Zero },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            drag += amount
                                            val from = rows.indexOfFirst { it.id == row.id }
                                            if (from >= 0) {
                                                val center = origin + drag + Offset(cellPx / 2f, cellPx / 2f)
                                                val col = (center.x / stepPx).roundToInt().coerceIn(0, columns - 1)
                                                val line = (center.y / stepPx).roundToInt().coerceAtLeast(0)
                                                val to = (line * columns + col).coerceIn(0, rows.lastIndex)
                                                if (to != from) rows.add(to, rows.removeAt(from))
                                            }
                                        },
                                    )
                                },
                        ) {
                            KitSurface(shape = RoundedCornerShape(18.dp), color = Kit.colors.soft) {
                                Box(Modifier.fillMaxSize().padding(KitSpacing.sm), contentAlignment = Alignment.Center) {
                                    AsyncImage(model = safeWebSource(row.thumb.orEmpty()), contentDescription = row.label, imageLoader = loader, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderPage(title: String, hint: String, rows: SnapshotStateList<OrderRow>, loader: ImageLoader?, busy: Boolean, changed: Boolean, onSave: () -> Unit, onCancel: () -> Unit) {
    val listState = rememberLazyListState()
    val step = with(LocalDensity.current) { OrderRowHeight.toPx() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        KitTopBar(title, onBack = onCancel) { KitTextAction("保存", onSave, enabled = changed && !busy) }
        Text(hint, Modifier.padding(horizontal = Kit.sizes.page, vertical = KitSpacing.xs), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(horizontal = Kit.sizes.page, vertical = KitSpacing.xs)) {
            itemsIndexed(rows, key = { _, r -> r.id }) { index, row ->
                val active = dragging == row.id
                Row(
                    Modifier.fillMaxWidth().height(OrderRowHeight)
                        .zIndex(if (active) 1f else 0f)
                        .graphicsLayer { translationY = if (active) offset else 0f }
                        .pointerInput(row.id, busy, rows.size) {
                            if (busy) return@pointerInput
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragging = row.id; offset = 0f },
                                onDragEnd = { dragging = null; offset = 0f },
                                onDragCancel = { dragging = null; offset = 0f },
                                onDrag = { change, amount ->
                                    change.consume()
                                    offset += amount.y
                                    val from = rows.indexOfFirst { it.id == row.id }
                                    if (from >= 0) {
                                        val to = (from + (offset / step).roundToInt()).coerceIn(0, rows.lastIndex)
                                        if (to != from) {
                                            rows.add(to, rows.removeAt(from))
                                            offset -= (to - from) * step
                                        }
                                    }
                                },
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                ) {
                    Text("${index + 1}", Modifier.width(20.dp), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                    Text(row.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(KitIcons.SwapVert, contentDescription = "拖动排序", tint = Kit.colors.muted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
