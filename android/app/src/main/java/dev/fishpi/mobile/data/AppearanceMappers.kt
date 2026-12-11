package dev.fishpi.mobile.data

import dev.fishpi.mobile.domain.appearance.AppearanceQuote
import org.json.JSONObject

internal fun AppearanceQuote.json(): JSONObject = JSONObject().put("productId", productId).put("revision", revision).put("days", days).put("points", points)

data class AppearanceShopItem(val id: String, val kind: String, val styleId: String, val name: String, val version: Long, val enabled: Boolean, val vipIncluded: Boolean, val quotes: List<AppearanceQuote>)
data class PublishedBubble(val id: String, val name: String, val access: String, val style: String, val revision: Long)
data class AppearanceEntitlement(val productId: String, val expiresAt: Long)
data class AppearanceInventory(val entitlements: List<AppearanceEntitlement>, val mountId: String, val serverNow: Long, val balance: Long) {
    fun expiry(id: String): Long? = entitlements.filter { it.productId == id }.maxOfOrNull { it.expiresAt }
}
data class AppearancePurchaseResult(val id: String, val productId: String, val paidPoints: Long, val expiresAt: Long) {
    init { require(id.isNotBlank() && productId.isNotBlank() && paidPoints > 0 && expiresAt > 0) }
}
sealed interface MembershipStatus {
    data object Inactive : MembershipStatus
    data class Active(val level: String, val expiresAt: Long?) : MembershipStatus
    val active: Boolean get() = this is Active
}

internal fun JSONObject.toQuote() = AppearanceQuote(getString("productId"), getLong("revision"), getInt("days"), getLong("points"))
private inline fun <T> JSONObject.rows(key: String = "list", map: (JSONObject) -> T): List<T> = getJSONArray(key).mapObjects(map)
private inline fun <T> List<T>.withUniqueIds(id: (T) -> String): List<T> = also { rows ->
    val seen = mutableSetOf<String>()
    require(rows.all { id(it).let { value -> value.isNotBlank() && seen.add(value) } })
}
internal fun JSONObject.toAppearanceShopItemList(): List<AppearanceShopItem> = rows { p ->
    val id = p.getString("id")
    val quotes = p.rows("quotes") { it.toQuote().also { q -> require(q.productId == id) } }
    AppearanceShopItem(id, p.getString("kind"), p.getString("styleId"), p.getString("name"), p.getLong("version"), p.getBoolean("enabled"), p.getBoolean("vipIncluded"), quotes)
}.withUniqueIds { it.id }
internal fun JSONObject.toPublishedBubbles(): List<PublishedBubble> = rows { b ->
    PublishedBubble(b.getString("id"), b.getString("name"), b.getString("access"), b.getJSONObject("style").toString(), b.getLong("revision"))
}.withUniqueIds { it.id }
internal fun JSONObject.toAppearanceInventory() = AppearanceInventory(rows { AppearanceEntitlement(it.getString("productId"), it.getLong("expiresAt")) }, getString("mountId"), getLong("serverNow"), getLong("balance"))
internal fun JSONObject.toAppearancePurchaseResult() = AppearancePurchaseResult(getString("id"), getString("productId"), getLong("paidPoints"), getLong("expiresAt"))
internal fun JSONObject.toMembershipStatus(): MembershipStatus = if (!getBoolean("active")) MembershipStatus.Inactive else MembershipStatus.Active(getString("levelCode"), if (isNull("expiresAt")) null else getLong("expiresAt"))
internal fun JSONObject.toEquippedAppearance() = ChatAppearanceSnapshot(bubbleId = getString("bubbleId"), frameId = getString("frameId"), version = Math.toIntExact(getLong("version")))
