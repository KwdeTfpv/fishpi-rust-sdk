package dev.fishpi.mobile.feature.chat.appearance

import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.shared.message.native.ChatAppearanceCatalog
import dev.fishpi.mobile.shared.message.native.ChatAppearanceSupport
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class AppearanceProductKind(val wire: String) { Bubble("bubble"), Frame("frame") }

data class AppearanceProductCard(
    val styleId: String, val kind: AppearanceProductKind, val name: String, val sku: AppearanceShopItem?,
    val bubbleStyleJson: String?, val entitlementExpiresAt: Long?, val supported: Boolean, val equipped: Boolean,
    val selectable: Boolean, val purchasable: Boolean, val statusText: String,
)

internal fun appearanceDate(ms: Long): String = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms))

internal fun buildAppearanceProductCards(kind: AppearanceProductKind, shop: AppearanceShopUiState, current: ChatAppearanceSnapshot?): List<AppearanceProductCard> {
    val bubble = kind == AppearanceProductKind.Bubble
    val local = if (bubble) ChatAppearanceCatalog.bubbles else ChatAppearanceCatalog.frames
    val products = shop.items.filter { it.kind == kind.wire }
    val published = if (bubble) shop.bubbles.associateBy { it.id } else emptyMap()
    val equipped = if (bubble) current?.bubbleId else current?.frameId
    val ids = (local.map { it.id } + listOf(if (bubble) "classic" else "none") + published.keys + products.map { it.styleId } + listOfNotNull(equipped)).distinct()
    return ids.flatMap { id ->
        val matches = products.filter { it.styleId == id }
        val variants: List<AppearanceShopItem?> = if (matches.isEmpty()) listOf(null) else matches
        variants.map { sku ->
            val item = published[id]; val option = local.find { it.id == id }
            val supported = (sku == null || sku.version == 1L) && (if (bubble) item != null || ChatAppearanceSupport.supportsBubble(id) else ChatAppearanceSupport.supportsFrame(id))
            val expiry = sku?.let { shop.inventory?.expiry(it.id) }
            val now = shop.inventory?.serverNow
            val owned = expiry != null && now != null && expiry > now
            val vip = shop.membership?.active
            val memberAccess = sku?.vipIncluded ?: (item?.access == "vip")
            val free = sku == null && (id == (if (bubble) "classic" else "none") || item?.access == "free")
            val checkFrameOnServer = !bubble && sku == null && option?.access in setOf("免费", "会员") && shop.phase == AppearanceShopPhase.Ready
            val on = id == equipped
            val available = sku?.enabled != false
            val selectable = supported && !on && available && (owned || free || memberAccess && vip == true || checkFrameOnServer)
            val purchasable = supported && sku?.enabled == true && sku.quotes.isNotEmpty() && shop.inventory != null && (!memberAccess || vip == false) && shop.journalError == null
            val status = when {
                !supported -> "暂不支持"
                on -> "正在使用"
                !available -> "已下架"
                owned -> "已拥有 · 有效期至 ${appearanceDate(requireNotNull(expiry))}"
                free -> "免费"
                memberAccess && vip == true -> "会员专享"
                memberAccess && vip == null -> "正在确认会员"
                sku != null && shop.inventory == null -> "正在读取购买信息"
                purchasable && expiry != null -> "已到期 · 可续费"
                purchasable -> "可购买"
                memberAccess -> "会员专享"
                checkFrameOnServer -> "免费使用"
                sku == null -> "暂未拥有"
                else -> "暂不可购买"
            }
            AppearanceProductCard(id, kind, sku?.name ?: item?.name ?: option?.label ?: id, sku, item?.style, expiry, supported, on, selectable, purchasable, status)
        }
    }
}
