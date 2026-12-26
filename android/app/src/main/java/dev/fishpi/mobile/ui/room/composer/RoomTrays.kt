package dev.fishpi.mobile.ui.room.composer

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.components.ChatToolAction
import dev.fishpi.mobile.ui.content.EmojiChoice
import dev.fishpi.mobile.ui.content.EmojiGroupChoice
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitChip
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.motion.fishCombinedClickable
import dev.fishpi.mobile.ui.overlay.LocalMediaOverlay
import dev.fishpi.mobile.ui.overlay.rememberImagePreview

private const val ToolColumns = 4
private const val EmojiColumns = 5
private const val ToolRows = 2
private const val ToolsPerPage = ToolColumns * ToolRows

@Composable
internal fun RoomToolTray(actions: List<ChatToolAction>, maxHeight: Dp) {
    val c = Kit.colors
    val pages = actions.chunked(ToolsPerPage).ifEmpty { listOf(emptyList()) }
    val pager = rememberPagerState(pageCount = { pages.size })
    Column(Modifier.fillMaxWidth().height(maxHeight)) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().weight(1f)) { index ->
            Column(Modifier.fillMaxSize().padding(horizontal = KitSpacing.lg), verticalArrangement = Arrangement.SpaceEvenly) {
                pages[index].chunked(ToolColumns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        row.forEach { action ->
                            Box(Modifier.weight(1f)) { ToolCell(action) }
                        }
                        repeat(ToolColumns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (pages.size > 1) {
            val dotShape = CircleShape
            Row(
                Modifier.fillMaxWidth().padding(bottom = KitSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                pages.indices.forEach { index ->
                    val active = index == pager.currentPage
                    Box(
                        Modifier.size(6.dp).background(
                            if (active) c.text else c.outline.copy(alpha = 0.5f),
                            dotShape,
                        ),
                    )
                }
            }
        }
        Spacer(Modifier.height(if (pages.size > 1) 0.dp else KitSpacing.sm))
    }
}

@Composable
private fun ToolCell(action: ChatToolAction) {
    val c = Kit.colors
    val cellShape = MaterialTheme.shapes.medium
    val ink = when (action.id) {
        "gallery" -> c.success
        "camera", "barrager" -> c.cool
        "qr-scan", "red-packet", "plugins" -> c.warm
        else -> c.link
    }
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            .clickable(enabled = action.enabled, role = Role.Button, onClick = action.onClick)
            .padding(KitSpacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(KitSpacing.touch - KitSpacing.sm).background(ink.copy(alpha = 0.13f), cellShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(action.icon, null, tint = ink, modifier = Modifier.size(KitSpacing.xl))
        }
        Spacer(Modifier.height(KitSpacing.xs))
        Text(
            action.label,
            style = MaterialTheme.typography.labelMedium,
            color = c.text,
            maxLines = 1,
        )
    }
}

@Composable
internal fun EmojiChoiceTray(
    groups: List<EmojiGroupChoice>, items: List<EmojiChoice>, selected: String,
    loading: Boolean, error: String?, onGroup: (String) -> Unit, onPick: (EmojiChoice) -> Unit,
    onRetry: () -> Unit, onManage: (() -> Unit)?, maxHeight: Dp,
) {
    val c = Kit.colors
    val loader = rememberFishPiImageLoader()
    val viewer = LocalMediaOverlay.current
    var expanded by remember { mutableStateOf(false) }
    val collapsed = minOf(maxHeight, 360.dp)
    val expandedHeight = minOf(maxHeight, 520.dp)
    val trayHeight by animateDpAsState(if (expanded) expandedHeight else collapsed, tween(180), label = "emoji-tray-height")
    val gridShape = RoundedCornerShape(KitSpacing.sm)
    Column(Modifier.fillMaxWidth().height(trayHeight).padding(horizontal = KitSpacing.sm)) {
        LazyRow(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            items(groups, key = { it.id }) { g ->
                KitChip(g.name.ifBlank { "默认分组" }, g.id == selected, { onGroup(g.id) })
            }
            if (expandedHeight > collapsed) item { KitTextAction(if (expanded) "收起" else "展开", { expanded = !expanded }, compact = true) }
            if (onManage != null) item { KitTextAction("管理", onManage, compact = true) }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                loading -> Text("正在加载表情…", color = c.muted, modifier = Modifier.padding(KitSpacing.sm))
                error != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(error, modifier = Modifier.weight(1f), color = c.text, maxLines = 2)
                    KitTextAction("重试", onRetry, compact = true)
                }
                groups.isEmpty() || items.isEmpty() -> Text(if (groups.isEmpty()) "还没有表情分组" else "这个分组还没有表情", color = c.muted, modifier = Modifier.padding(KitSpacing.sm))
                else -> LazyVerticalGrid(columns = GridCells.Fixed(EmojiColumns), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = KitSpacing.sm), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    items(items, key = { it.id }) { emoji ->
                        val preview = rememberImagePreview(emoji.url)
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(gridShape)
                            .fishCombinedClickable(
                                role = Role.Button,
                                onLongClick = { if (emoji.url.isNotBlank()) viewer.open(listOf(emoji.url), 0, preview.frame()) },
                                onClick = { onPick(emoji) },
                            ).padding(KitSpacing.xs)) {
                            AsyncImage(model = emoji.url, onSuccess = preview::loaded, imageLoader = loader, contentDescription = emoji.name.ifBlank { "表情" }, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}
