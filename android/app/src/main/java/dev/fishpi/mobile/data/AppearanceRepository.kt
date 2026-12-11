package dev.fishpi.mobile.data

import dev.fishpi.mobile.domain.appearance.AppearanceQuote
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.accountData
import dev.fishpi.mobile.data.account.toAccountFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

internal sealed interface PurchaseOutcome {
    data class Confirmed(val receipt: AppearancePurchaseResult) : PurchaseOutcome
    data class Declined(val message: String) : PurchaseOutcome
    data class Review(val pending: PendingAppearancePurchase, val message: String) : PurchaseOutcome
}

internal class AppearanceRepository(private val handle: Long, private val journal: AppearancePurchaseJournal) {
    suspend fun equipped() = withContext(Dispatchers.IO) { accountData(AppearanceNative.equipped(handle)).toEquippedAppearance() }
    suspend fun equip(bubble: String, frame: String) = withContext(Dispatchers.IO) {
        accountData(AppearanceNative.equip(handle, bubble, frame, UUID.randomUUID().toString())).toEquippedAppearance()
    }
    suspend fun catalog() = withContext(Dispatchers.IO) { accountData(AppearanceNative.catalog(handle)).toAppearanceShopItemList() }
    suspend fun bubbles() = withContext(Dispatchers.IO) { accountData(AppearanceNative.bubbles(handle)).toPublishedBubbles() }
    suspend fun membership() = withContext(Dispatchers.IO) { accountData(AppearanceNative.membership(handle)).toMembershipStatus() }
    suspend fun inventory() = withContext(Dispatchers.IO) { accountData(AppearanceNative.inventory(handle)).toAppearanceInventory() }
    suspend fun pending() = withContext(Dispatchers.IO) { journal.read() }
    suspend fun acknowledge(key: String) = withContext(Dispatchers.IO) {
        check(!journal.isRunning(key)) { "订单仍在提交，请稍后再核对" }; journal.clear(key)
    }
    fun isRunning(key: String) = journal.isRunning(key)
    suspend fun purchase(quote: AppearanceQuote, previousExpiry: Long?): PurchaseOutcome = withContext(Dispatchers.IO) {
        val order = PendingAppearancePurchase(quote, UUID.randomUUID().toString(), previousExpiry)
        if (!journal.begin(order)) {
            val other = journal.read()
            return@withContext if (other == null) PurchaseOutcome.Declined("另一笔购买仍在处理中") else PurchaseOutcome.Review(other, "请先核对上一次购买。")
        }
        try {
            val data = accountData(AppearanceNative.purchase(handle, quote.productId, quote.days, quote.revision, quote.points, order.key))
            val result = when (data.getString("outcome")) {
                "confirmed" -> PurchaseOutcome.Confirmed(data.getJSONObject("receipt").toAppearancePurchaseResult())
                "quote_changed" -> PurchaseOutcome.Declined("商品已下架、租期不可用或报价已更新；未提交购买。请刷新并重新确认。")
                "not_submitted" -> PurchaseOutcome.Declined("未提交购买。${data.getJSONObject("failure").toAccountFailure().appearanceMessage()}")
                "purchase_error" -> {
                    val e = data.getJSONObject("failure").toAccountFailure()
                    if (e.code != "idempotency_conflict" && (e.status in setOf(400,401,402,403,404,409,410,412,422,429) || e.code == "insufficient_scope")) PurchaseOutcome.Declined(e.appearanceMessage())
                    else PurchaseOutcome.Review(order, e.appearanceMessage())
                }
                else -> PurchaseOutcome.Review(order, "未能识别购买回执。")
            }
            if (result !is PurchaseOutcome.Review) journal.clear(order.key)
            result
        } catch (e: Exception) {
            PurchaseOutcome.Review(order, e.appearanceMessage())
        } finally {
            journal.end(order.key)
        }
    }
}

internal fun Throwable.appearanceMessage(): String {
    val failure = this as? AccountFailure ?: return if (this is java.io.IOException) "本地核对记录读写失败。" else "未能读取有效的外观数据。"
    return when {
        failure.code == "website_only" -> "设置聊天外观仅支持网站账号会话；当前登录方式不可用。"
        failure.code == "insufficient_scope" -> "当前会话缺少此操作的权限。"
        failure.code == "appearance_included_in_vip" -> "会员已包含此商品，无需购买。"
        failure.code == "duration_unavailable" -> "此租期已不可用，请重新选择。"
        failure.code == "insufficient_points" -> "积分不足，无法购买。"
        failure.kind == "expired" || failure.status == 401 -> "登录会话已失效，请返回账号页处理。"
        failure.status == 403 -> "当前账号无权执行此操作。"
        failure.status == 409 -> "商品或权益状态已改变，请重新读取。"
        failure.status == 429 -> failure.retryAfter?.let { "请求过于频繁，请在 $it 秒后再试。" } ?: "请求过于频繁，请稍后再试。"
        failure.kind == "network" -> "连接中断，未收到确认。"
        failure.kind == "storage" -> "账号存储不可用。"
        failure.kind == "protocol" -> "服务响应不符合协议。"
        else -> "操作未获确认${failure.status?.let { "（HTTP $it）" }.orEmpty()}。"
    }
}
