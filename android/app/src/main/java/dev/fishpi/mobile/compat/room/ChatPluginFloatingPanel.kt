package dev.fishpi.mobile.compat.room

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import dev.fishpi.mobile.FishPiTheme
import dev.fishpi.mobile.LocalFishPiPalette
import dev.fishpi.mobile.platform.PluginFloatStore
import dev.fishpi.mobile.plugin.PluginToolbarAction
import dev.fishpi.mobile.plugin.PluginToolbarEntry
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.shared.content.safeWebSource
import dev.fishpi.mobile.ui.components.consumeTaps
import dev.fishpi.mobile.ui.kit.KitIcons
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal class PluginFloatState(private val store: PluginFloatStore) {
    var visible by mutableStateOf(store.visible)
        private set
    var expandedId by mutableStateOf<String?>(null)
    var offset by mutableStateOf(store.offset)

    fun toggle() {
        visible = !visible
        if (!visible) expandedId = null
        store.visible = visible
    }
}

@Composable
internal fun rememberPluginFloatState(): PluginFloatState {
    val context = LocalContext.current
    val store = remember(context) { PluginFloatStore(context) }
    val state = remember(store) { PluginFloatState(store) }
    val position = state.offset
    LaunchedEffect(store, position) {
        if (position != null) {
            delay(220)
            store.offset = position
        }
    }
    return state
}

@Composable
internal fun ChatPluginFloatingPanel(
    entries: List<PluginToolbarEntry>,
    state: PluginFloatState,
    onAction: (PluginToolbarEntry, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pluginToolbarGroups = remember(entries) {
        entries
            .groupBy { it.pluginId }
            .map { (pluginId, entries) ->
                ChatPluginToolbarGroup(
                    pluginId = pluginId,
                    title = entries.firstOrNull { it.title.isNotBlank() }?.title?.trim()
                        ?: pluginId.substringAfterLast('/').ifBlank { "插件" },
                    icon = entries.firstOrNull { it.icon.isNotBlank() }?.icon.orEmpty(),
                    entries = entries,
                )
            }
    }
    LaunchedEffect(pluginToolbarGroups) {
        if (state.expandedId != null && pluginToolbarGroups.none { it.pluginId == state.expandedId }) {
            state.expandedId = null
        }
    }
    if (pluginToolbarGroups.isEmpty() || !state.visible) return
    PluginPanel(
        groups = pluginToolbarGroups,
        expandedPluginId = state.expandedId,
        offset = state.offset,
        onOffsetChange = { state.offset = it },
        onDismiss = { state.expandedId = null },
        onSelectPlugin = { state.expandedId = if (state.expandedId == it.pluginId) null else it.pluginId },
        onAction = { entry, action -> onAction(entry, action.id) },
        modifier = modifier,
    )
}

private data class ChatPluginToolbarGroup(
    val pluginId: String,
    val title: String,
    val icon: String = "",
    val entries: List<PluginToolbarEntry>,
)

@Composable
private fun PluginPanel(
    groups: List<ChatPluginToolbarGroup>,
    expandedPluginId: String?,
    offset: IntOffset?,
    onOffsetChange: (IntOffset) -> Unit,
    onDismiss: () -> Unit,
    onSelectPlugin: (ChatPluginToolbarGroup) -> Unit,
    onAction: (PluginToolbarEntry, PluginToolbarAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val selectedGroup = groups.firstOrNull { it.pluginId == expandedPluginId }
    var parentSize by remember { mutableStateOf(IntSize.Zero) }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    val defaultMargin = with(density) { 14.dp.roundToPx() }
    val bottomLift = with(density) { 94.dp.roundToPx() }
    val bookmarkInset = with(density) { 8.dp.roundToPx() }
    val snapThreshold = with(density) { 22.dp.roundToPx() }
    LaunchedEffect(offset, parentSize, panelSize, defaultMargin, bottomLift, bookmarkInset) {
        if (
            offset == null &&
            parentSize.width > 0 &&
            parentSize.height > 0 &&
            panelSize.width > 0 &&
            panelSize.height > 0
        ) {
            onOffsetChange(
                coercePluginFloatingOffset(
                    offset = IntOffset(
                        x = parentSize.width - panelSize.width - defaultMargin,
                        y = parentSize.height - panelSize.height - bottomLift,
                    ),
                    parentSize = parentSize,
                    panelSize = panelSize,
                    edgeInset = bookmarkInset,
                )
            )
        }
    }
    val clampedOffset = remember(offset, parentSize, panelSize, bookmarkInset) {
        coercePluginFloatingOffset(
            offset = offset ?: IntOffset.Zero,
            parentSize = parentSize,
            panelSize = panelSize,
            edgeInset = bookmarkInset,
        )
    }
    val latestClampedOffset by rememberUpdatedState(clampedOffset)
    val expandUp = parentSize.height > 0 && clampedOffset.y + (panelSize.height / 2) > parentSize.height / 2
    val actions = remember(selectedGroup) {
        selectedGroup
            ?.entries
            ?.flatMap { entry -> entry.actions.map { entry to it } }
            .orEmpty()
    }
    val stackActions = selectedGroup != null && (
        actions.size > 2 ||
            clampedOffset.x < with(density) { 56.dp.roundToPx() } ||
            (parentSize.width > 0 && parentSize.width - (clampedOffset.x + panelSize.width) < with(density) { 56.dp.roundToPx() })
        )
    Box(
        modifier = modifier
            .onSizeChanged { parentSize = it },
    ) {
        val panelShape = RoundedCornerShape(FishPiTheme.radiusBox + 4.dp)
        Box(
            modifier = Modifier
                .offset { clampedOffset }
                .onSizeChanged { panelSize = it }
                .widthIn(min = 116.dp, max = 260.dp)
                .clip(panelShape)
                .background(dev.fishpi.mobile.ui.kit.Kit.colors.surface)
                .border(FishPiTheme.borderWidth, dev.fishpi.mobile.ui.kit.Kit.colors.outline, panelShape)
                .pointerInput(parentSize, panelSize) {
                    var dragOffset = IntOffset.Zero
                    detectDragGestures(
                        onDragStart = {
                            dragOffset = latestClampedOffset
                        },
                        onDragEnd = {
                            onOffsetChange(
                                snapPluginFloatingOffset(
                                    offset = dragOffset,
                                    parentSize = parentSize,
                                    panelSize = panelSize,
                                    edgeInset = bookmarkInset,
                                    threshold = snapThreshold,
                                )
                            )
                        },
                        onDragCancel = {
                            onOffsetChange(
                                coercePluginFloatingOffset(
                                    offset = dragOffset,
                                    parentSize = parentSize,
                                    panelSize = panelSize,
                                    edgeInset = bookmarkInset,
                                )
                            )
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        dragOffset = IntOffset(
                            x = dragOffset.x + dragAmount.x.roundToInt(),
                            y = dragOffset.y + dragAmount.y.roundToInt(),
                        )
                        onOffsetChange(
                            coercePluginFloatingOffset(
                                offset = dragOffset,
                                parentSize = parentSize,
                                panelSize = panelSize,
                                edgeInset = bookmarkInset,
                            )
                        )
                    }
                }
                .consumeTaps(),
        ) {
            PluginFloatingContent(
                groups = groups,
                selectedGroup = selectedGroup,
                selectedActions = actions,
                expandUp = expandUp,
                stackActions = stackActions,
                onDismiss = onDismiss,
                onSelectPlugin = onSelectPlugin,
                onAction = onAction,
            )
        }
    }
}

@Composable
private fun PluginFloatingContent(
    groups: List<ChatPluginToolbarGroup>,
    selectedGroup: ChatPluginToolbarGroup?,
    selectedActions: List<Pair<PluginToolbarEntry, PluginToolbarAction>>,
    expandUp: Boolean,
    stackActions: Boolean,
    onDismiss: () -> Unit,
    onSelectPlugin: (ChatPluginToolbarGroup) -> Unit,
    onAction: (PluginToolbarEntry, PluginToolbarAction) -> Unit,
) {
    val palette = LocalFishPiPalette.current

    @Composable
    fun SelectedPluginRow() {
        if (selectedGroup == null) return
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            PluginFloatingChip(
                text = selectedGroup.title,
                icon = selectedGroup.icon,
                selected = true,
                onClick = { onSelectPlugin(selectedGroup) },
                modifier = Modifier.weight(1f, fill = false),
            )
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KitIcons.Close,
                    contentDescription = "收起插件动作",
                    tint = palette.weakText,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }

    @Composable
    fun ChipFlow() {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selectedGroup == null) {
                groups.forEach { group ->
                    val enabled = group.entries.any { entry -> entry.actions.any { it.enabled } }
                    PluginFloatingChip(
                        text = group.title,
                        icon = group.icon,
                        enabled = enabled,
                        selected = false,
                        onClick = { onSelectPlugin(group) },
                    )
                }
            } else {
                selectedActions.forEach { (entry, action) ->
                    PluginFloatingChip(
                        text = action.label,
                        icon = action.icon,
                        enabled = action.enabled,
                        selected = false,
                        onClick = { onAction(entry, action) },
                    )
                }
            }
        }
    }

    @Composable
    fun ActionStack() {
        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            selectedActions.forEach { (entry, action) ->
                PluginFloatingChip(
                    text = action.label,
                    icon = action.icon,
                    enabled = action.enabled,
                    selected = false,
                    onClick = { onAction(entry, action) },
                    modifier = Modifier.widthIn(max = 172.dp),
                )
            }
        }
    }

    Column(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (selectedGroup != null && expandUp) {
            if (stackActions) ActionStack() else ChipFlow()
            SelectedPluginRow()
        } else {
            SelectedPluginRow()
            if (stackActions) ActionStack() else ChipFlow()
        }
    }
}

@Composable
private fun PluginFloatingChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String = "",
    enabled: Boolean = true,
    selected: Boolean = false,
) {
    val palette = LocalFishPiPalette.current
    val shape = RoundedCornerShape(FishPiTheme.radiusSelector)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) dev.fishpi.mobile.ui.kit.Kit.colors.outgoing else dev.fishpi.mobile.ui.kit.Kit.colors.raised)
            .border(FishPiTheme.borderWidth, dev.fishpi.mobile.ui.kit.Kit.colors.outline, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon.isNotBlank()) {
            PluginFloatingIcon(icon, enabled, selected)
        } else {
            PluginFloatingDot(enabled, selected)
        }
        Text(
            text = text,
            color = when {
                !enabled -> palette.weakText.copy(alpha = 0.50f)
                selected -> palette.accent
                else -> palette.onSurface
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PluginFloatingIcon(icon: String, enabled: Boolean, selected: Boolean) {
    val palette = LocalFishPiPalette.current
    val source = remember(icon) {
        if (icon.startsWith("http://") || icon.startsWith("https://")) safeWebSource(icon) else null
    }
    if (source != null) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(source).size(Size(48, 48)).build(),
            imageLoader = rememberFishPiImageLoader(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(15.dp),
            loading = {},
            error = { PluginFloatingDot(enabled, selected) },
        )
        return
    }
    val symbol = icon.trim()
    if (symbol.isNotEmpty()) {
        Text(
            text = symbol,
            color = when {
                !enabled -> palette.weakText.copy(alpha = 0.50f)
                selected -> palette.accent
                else -> palette.onSurface
            },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    } else {
        PluginFloatingDot(enabled, selected)
    }
}

@Composable
private fun PluginFloatingDot(enabled: Boolean, selected: Boolean) {
    val palette = LocalFishPiPalette.current
    Box(
        modifier = Modifier
            .size(5.dp)
            .clip(CircleShape)
            .background(
                when {
                    !enabled -> palette.weakText.copy(alpha = 0.30f)
                    selected -> palette.accent
                    else -> palette.accent.copy(alpha = 0.74f)
                }
            ),
    )
}

private fun coercePluginFloatingOffset(
    offset: IntOffset,
    parentSize: IntSize,
    panelSize: IntSize,
    edgeInset: Int,
): IntOffset {
    if (parentSize.width <= 0 || parentSize.height <= 0 || panelSize.width <= 0 || panelSize.height <= 0) {
        return offset
    }
    val minX = -edgeInset
    val maxX = (parentSize.width - panelSize.width + edgeInset).coerceAtLeast(minX)
    val minY = edgeInset
    val maxY = (parentSize.height - panelSize.height - edgeInset).coerceAtLeast(minY)
    return IntOffset(
        x = offset.x.coerceIn(minX, maxX),
        y = offset.y.coerceIn(minY, maxY),
    )
}

private fun snapPluginFloatingOffset(
    offset: IntOffset,
    parentSize: IntSize,
    panelSize: IntSize,
    edgeInset: Int,
    threshold: Int,
): IntOffset {
    val clamped = coercePluginFloatingOffset(offset, parentSize, panelSize, edgeInset)
    if (parentSize.width <= 0 || panelSize.width <= 0) {
        return clamped
    }
    val rightBookmarkX = parentSize.width - panelSize.width + edgeInset
    val snappedX = when {
        clamped.x <= threshold -> -edgeInset
        parentSize.width - (clamped.x + panelSize.width) <= threshold -> rightBookmarkX
        else -> clamped.x
    }
    return clamped.copy(x = snappedX)
}
