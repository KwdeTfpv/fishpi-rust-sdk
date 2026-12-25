package dev.fishpi.mobile.compat.looks

import dev.fishpi.mobile.ui.components.FishPiFullScreenDialog

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.fishpi.mobile.data.ChatAppearanceSnapshot
import dev.fishpi.mobile.data.MembershipStatus
import dev.fishpi.mobile.feature.chat.ChatAppearanceUiState
import dev.fishpi.mobile.feature.chat.appearance.AppearanceProductCard
import dev.fishpi.mobile.feature.chat.appearance.AppearanceProductKind
import dev.fishpi.mobile.feature.chat.appearance.AppearancePurchaseUiState
import dev.fishpi.mobile.feature.chat.appearance.AppearanceShopUiState
import dev.fishpi.mobile.feature.chat.appearance.buildAppearanceProductCards
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.shared.message.native.ChatAppearancePreviewView
import dev.fishpi.mobile.shared.message.native.ChatAppearanceRenderer
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.looks.ConfirmDuration
import dev.fishpi.mobile.ui.looks.PurchaseStatus

@Composable
internal fun RoomLooks(
    appearance: ChatAppearanceUiState,
    shop: AppearanceShopUiState,
    avatarUrl: String,
    onDismiss: () -> Unit,
    onSelectBubble: (String) -> Unit,
    onSelectFrame: (String) -> Unit,
    onSave: () -> Unit,
    onRetryEquip: () -> Unit,
    onRefresh: () -> Unit,
    onConfirmPurchase: (dev.fishpi.mobile.domain.appearance.AppearanceQuote) -> Unit,
    onRetryPurchase: () -> Unit,
    onDismissPurchase: () -> Unit,
) {
    var target by remember { mutableStateOf<AppearanceProductCard?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }
    val current = appearance.current
    var bubble by remember(current?.bubbleId) { mutableStateOf(current?.bubbleId ?: appearance.bubbleId) }
    var frame by remember(current?.frameId) { mutableStateOf(current?.frameId ?: appearance.frameId) }
    val cards = remember(shop.items, shop.bubbles, shop.inventory, shop.membership, shop.phase, shop.journalError, current) {
        AppearanceProductKind.entries.flatMap { type -> buildAppearanceProductCards(type, shop, current) }
    }
    val bubbles = cards.filter { it.kind == AppearanceProductKind.Bubble }
    val frames = cards.filter { it.kind == AppearanceProductKind.Frame }
    var bubbleSku by remember(current?.bubbleId) { mutableStateOf<String?>(null) }
    var frameSku by remember(current?.frameId) { mutableStateOf<String?>(null) }
    val bubbleCard = bubbles.firstOrNull { it.styleId == bubble && (bubbleSku == null || it.sku?.id == bubbleSku) }
    val frameCard = frames.firstOrNull { it.styleId == frame && (frameSku == null || it.sku?.id == frameSku) }
    val review = shop.purchase as? AppearancePurchaseUiState.Review
    var postponed by remember(review?.key) { mutableStateOf(false) }
    val locked = appearance.isSaving || appearance.isLoading || appearance.pendingIdempotencyKey != null || shop.purchase is AppearancePurchaseUiState.Submitting
    val canWrite = current != null && !locked
    val dirty = current != null && (bubble != current.bubbleId || frame != current.frameId)
    val purchaseCard = listOfNotNull(bubbleCard, frameCard).firstOrNull { !it.equipped && !it.selectable && it.purchasable }
    val previewJson = bubbleCard?.bubbleStyleJson
        ?: current?.takeIf { it.bubbleId == bubble }?.bubbleStyleJson
    val list = if (tab == 0) bubbles else frames

    fun equip() {
        if (!canWrite) return
        onSelectBubble(bubble)
        onSelectFrame(frame)
        onSave()
    }

    fun tryOn(card: AppearanceProductCard) {
        if (card.kind == AppearanceProductKind.Bubble) {
            bubble = card.styleId
            bubbleSku = card.sku?.id
            tab = 0
        } else {
            frame = card.styleId
            frameSku = card.sku?.id
            tab = 1
        }
    }

    FishPiFullScreenDialog(onDismissRequest = onDismiss, background = Kit.colors.bg) {
        KitPageColumn {
            KitTopBar("聊天外观", onDismiss) {
                KitIconAction(KitIcons.Refresh, "刷新", onRefresh, enabled = !locked)
            }
            PreviewStage(
                bubble = bubble,
                frame = frame,
                avatarUrl = avatarUrl,
                json = previewJson,
                dirty = dirty,
                saving = appearance.isSaving,
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        "${if (tab == 0) "气泡" else "头像框"} · ${(if (tab == 0) bubbleCard else frameCard)?.name ?: "默认"}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(
                            shop.balance?.let { "余额 $it 积分" },
                            (shop.membership as? MembershipStatus.Active)?.let { "会员 ${it.level}" },
                        ).joinToString(" · ").ifBlank { "余额与会员信息读取中" },
                        style = MaterialTheme.typography.labelSmall,
                        color = Kit.colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                when {
                    review != null -> KitButton("核对订单", { postponed = false })
                    purchaseCard != null -> KitButton("购买", { target = purchaseCard }, enabled = !locked && !shop.isLoading)
                    dirty -> KitButton("使用", { equip() }, enabled = canWrite && bubbleCard != null && frameCard != null)
                    else -> KitBadge("使用中")
                }
            }
            KitHairline()
            KitTabRow(
                listOf("气泡", "头像框"),
                tab,
                { tab = it },
                Modifier.padding(start = Kit.sizes.page, end = Kit.sizes.page, top = KitSpacing.sm, bottom = KitSpacing.xs),
            )
            val problems = listOfNotNull(shop.error, shop.inventoryError, shop.membershipError, shop.journalError, shop.bubblesError).distinct()
            if (problems.isNotEmpty()) {
                KitStatusLine(problems.joinToString("；"), "重新读取", onRefresh, !locked)
            }
            if (appearance.pendingIdempotencyKey != null && !appearance.isSaving) {
                KitStatusLine("装扮还在确认中", "继续确认", onRetryEquip, true)
            } else if (appearance.error != null) {
                KitStatusLine(appearance.error, "重试", onRefresh, true)
            }
            if (list.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    KitEmpty(if (tab == 0) "暂无气泡样式" else "暂无头像框样式")
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(
                        start = Kit.sizes.page,
                        end = Kit.sizes.page,
                        top = KitSpacing.xs,
                        bottom = KitSpacing.xl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                ) {
                    items(list, key = { "${it.kind}:${it.sku?.let { sku -> "sku:${sku.id}" } ?: "style:${it.styleId}"}" }) { card ->
                        LookTile(
                            card = card,
                            selected = card == (if (card.kind == AppearanceProductKind.Bubble) bubbleCard else frameCard),
                            onClick = { tryOn(card) },
                        )
                    }
                }
            }
            appearance.hint?.takeIf { it.isNotBlank() }?.let { hint ->
                Text(
                    hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = Kit.colors.muted,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.xs),
                )
            }
        }
        val purchaseTarget = target
        if (purchaseTarget != null && shop.purchase == null) {
            ConfirmDuration(purchaseTarget.name, purchaseTarget.sku?.quotes.orEmpty(), shop.balance, { target = null }) { quote ->
                target = null
                onConfirmPurchase(quote)
            }
        }
        shop.purchase?.takeUnless { it is AppearancePurchaseUiState.Review && postponed }?.let { purchase ->
            PurchaseStatus(purchase, purchase is AppearancePurchaseUiState.Submitting || (purchase is AppearancePurchaseUiState.Review && shop.isLoading), onRetryPurchase, onDismissPurchase) { postponed = true }
        }
    }
}

@Composable
private fun KitStatusLine(text: String, action: String, onAction: () -> Unit, enabled: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = Kit.colors.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        KitTextAction(action, onAction, enabled = enabled, compact = true)
    }
}

@Composable
private fun PreviewStage(
    bubble: String,
    frame: String,
    avatarUrl: String,
    json: String?,
    dirty: Boolean,
    saving: Boolean,
) {
    KitShowcase(Modifier.padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm)) {
        GearPreview(bubble, frame, avatarUrl, json)
        if (dirty) {
            KitBadge("预览中", modifier = Modifier.align(Alignment.TopStart).padding(KitSpacing.sm))
        }
        if (saving) {
            Text(
                "保存中…",
                style = MaterialTheme.typography.labelSmall,
                color = Kit.colors.muted,
                modifier = Modifier.align(Alignment.TopEnd).padding(KitSpacing.sm),
            )
        }
    }
}

@Composable
private fun LookTile(card: AppearanceProductCard, selected: Boolean, onClick: () -> Unit) {
    KitCard(
        modifier = Modifier.fillMaxWidth().height(112.dp),
        onClick = onClick,
        onClickLabel = "预览${card.name}",
        padding = PaddingValues(KitSpacing.sm),
        spacing = 2.dp,
    ) {
        Box(Modifier.fillMaxWidth().height(42.dp), contentAlignment = Alignment.Center) {
            LookGlyph(card)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            Text(
                card.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) Kit.colors.accent else Kit.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            when {
                card.equipped -> KitBadge("使用中")
                selected -> KitBadge("预览")
            }
        }
        Text(
            priceText(card),
            style = MaterialTheme.typography.labelSmall,
            color = Kit.colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun priceText(card: AppearanceProductCard): String {
    val price = card.sku?.quotes?.minOfOrNull { it.points }
    return when {
        card.equipped -> "正在使用"
        card.purchasable && price != null -> "$price 积分起"
        else -> card.statusText
    }
}

@Composable
private fun LookGlyph(card: AppearanceProductCard) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val dark = Kit.colors.bg.luminance() < .2f
    val neutral = Kit.colors.outline
    val snapshot = remember(card.styleId, card.kind, card.bubbleStyleJson) {
        ChatAppearanceSnapshot(
            bubbleId = if (card.kind == AppearanceProductKind.Bubble) card.styleId else "classic",
            frameId = if (card.kind == AppearanceProductKind.Frame) card.styleId else "none",
            bubbleStyleJson = card.bubbleStyleJson,
        )
    }
    Canvas(Modifier.fillMaxSize()) {
        val inset = 10.dp.toPx()
        if (card.kind == AppearanceProductKind.Frame && card.styleId == "none") {
            drawCircle(neutral.copy(alpha = .26f), radius = size.minDimension * .3f)
            return@Canvas
        }
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (card.kind == AppearanceProductKind.Bubble) {
                val visual = ChatAppearanceRenderer.bubble(snapshot, dark, true, context.resources, density) ?: return@drawIntoCanvas
                val top = inset
                val bottom = (size.height - inset).coerceAtLeast(top + 8.dp.toPx())
                visual.background.setBounds(inset.toInt(), top.toInt(), (size.width - inset).toInt(), bottom.toInt())
                visual.background.draw(native)
            } else {
                val visual = ChatAppearanceRenderer.avatarFrame(snapshot, dark, context.resources, density) ?: return@drawIntoCanvas
                val outer = (size.minDimension * .62f).coerceAtLeast(8.dp.toPx())
                val left = (size.width - outer) / 2f
                val top = (size.height - outer) / 2f
                visual.background.setBounds(left.toInt(), top.toInt(), (left + outer).toInt(), (top + outer).toInt())
                visual.background.draw(native)
            }
        }
    }
}

@Composable
private fun GearPreview(bubble: String, frame: String, avatar: String, json: String?) {
    val imageLoader = rememberFishPiImageLoader()
    val dark = Kit.colors.bg.luminance() < .2f
    val fill = Kit.colors.outgoing.toArgb()
    val ink = Kit.colors.text.toArgb()
    AndroidView(
        factory = { ChatAppearancePreviewView(it) },
        update = {
            it.bind(
                bubbleId = bubble,
                frameId = frame,
                dark = dark,
                classicFill = fill,
                classicText = ink,
                bubbleStyleJson = json,
                imageLoader = imageLoader,
                avatarUrl = avatar,
            )
        },
        modifier = Modifier.fillMaxSize(),
    )
}
