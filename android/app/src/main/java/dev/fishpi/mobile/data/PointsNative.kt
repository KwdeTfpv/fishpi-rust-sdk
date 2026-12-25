package dev.fishpi.mobile.data

import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object PointsNative {
    init {
        System.loadLibrary("fishpi_sdk")
    }

    external fun overview(owner: Long, todayStart: Long): String
    external fun ledger(owner: Long, page: Int): String
    external fun invitationStatus(owner: Long, code: String): String
    external fun invitationQuote(owner: Long, key: String): String
    external fun invitationPurchase(owner: Long, key: String): String
    external fun renameQuote(owner: Long, name: String, mode: Int, key: String): String
    external fun rename(owner: Long, name: String, mode: Int, key: String): String
    external fun useBagItem(owner: Long, code: String, key: String): String
    external fun donation(owner: Long): String
}

internal data class PointBagItem(val code: String, val count: Long)

internal data class BagUseReceipt(val kind: String, val remainingDays: Long, val streak: Long, val streakStart: Long, val bag: List<PointBagItem>)

internal data class PointLedgerRow(
    val time: Long,
    val amount: Long,
    val direction: String,
    val balance: Long,
    val type: Long,
    val displayType: String,
    val description: String,
)

internal data class PointLedgerPage(val rows: List<PointLedgerRow>, val page: Long, val more: Boolean)

internal data class PointsOverview(
    val balance: Long?,
    val todayCredits: Long,
    val todayDebits: Long,
    val ledger: PointLedgerPage,
    val bag: List<PointBagItem>,
)

internal data class InvitationStatusView(val code: String, val status: String)

internal data class InvitationQuote(val costPoints: Long, val balance: Long?, val recovering: Boolean = false)

internal data class InvitationReceipt(val code: String, val expiresAt: Long, val paidPoints: Long)

internal data class RenameQuote(
    val mode: String,
    val name: String,
    val balance: Long?,
    val nameCards: Long,
    val costPoints: Long?,
    val recovering: Boolean = false,
)

internal data class RenameReceipt(
    val mode: String,
    val userName: String,
    val paidPoints: Long?,
    val bag: List<PointBagItem>,
)

internal class PointsAccount(private val handle: Long) {
    suspend fun overview(todayStart: Long): PointsOverview = withContext(Dispatchers.IO) {
        val data = accountData(PointsNative.overview(handle, todayStart))
        PointsOverview(
            balance = data.longOrNull("balance"),
            todayCredits = data.optLong("todayCredits"),
            todayDebits = data.optLong("todayDebits"),
            ledger = data.getJSONObject("ledger").ledgerPage(),
            bag = data.getJSONObject("bag").bagItems(),
        )
    }

    suspend fun ledger(page: Int): PointLedgerPage = withContext(Dispatchers.IO) {
        accountData(PointsNative.ledger(handle, page)).ledgerPage()
    }

    suspend fun useBagItem(code: String, key: String): BagUseReceipt = withContext(Dispatchers.IO) {
        val data = accountData(PointsNative.useBagItem(handle, code, key))
        BagUseReceipt(
            kind = data.getString("kind"),
            remainingDays = data.optLong("remainingDays"),
            streak = data.optLong("streak"),
            streakStart = data.optLong("streakStart"),
            bag = data.getJSONObject("bag").bagItems(),
        )
    }

    suspend fun invitationStatus(code: String): InvitationStatusView = withContext(Dispatchers.IO) {
        val data = accountData(PointsNative.invitationStatus(handle, code))
        InvitationStatusView(data.getString("code"), data.getString("status"))
    }

    suspend fun invitationQuote(key: String): InvitationQuote = withContext(Dispatchers.IO) {
        val data = accountData(PointsNative.invitationQuote(handle, key))
        InvitationQuote(data.getLong("costPoints"), data.longOrNull("balance"))
    }

    suspend fun invitationPurchase(key: String): InvitationReceipt = withContext(Dispatchers.IO) {
        val data = accountData(PointsNative.invitationPurchase(handle, key))
        InvitationReceipt(data.getString("code"), data.getLong("expiresAt"), data.getLong("paidPoints"))
    }

    suspend fun renameQuote(name: String, mode: Int, key: String): RenameQuote = withContext(Dispatchers.IO) {
        val data = accountData(PointsNative.renameQuote(handle, name, mode, key))
        RenameQuote(
            mode = data.getString("mode"),
            name = data.getString("name"),
            balance = data.longOrNull("balance"),
            nameCards = data.optLong("nameCards"),
            costPoints = data.longOrNull("costPoints"),
        )
    }

    suspend fun rename(name: String, mode: Int, key: String): RenameReceipt = withContext(Dispatchers.IO) {
        val data = accountData(PointsNative.rename(handle, name, mode, key))
        RenameReceipt(
            mode = data.getString("mode"),
            userName = data.getString("userName"),
            paidPoints = data.longOrNull("paidPoints"),
            bag = data.optJSONObject("bag")?.bagItems().orEmpty(),
        )
    }

    suspend fun donation(): String = withContext(Dispatchers.IO) {
        accountData(PointsNative.donation(handle)).getString("url")
    }
}

internal fun JSONObject.ledgerPage(): PointLedgerPage = PointLedgerPage(
    rows = optJSONArray("rows")?.mapObjects { it.ledgerRow() }.orEmpty(),
    page = optLong("page"),
    more = optBoolean("more"),
)

internal fun JSONObject.ledgerRow(): PointLedgerRow = PointLedgerRow(
    time = getLong("time"),
    amount = getLong("amount"),
    direction = optString("direction"),
    balance = getLong("balance"),
    type = optLong("type"),
    displayType = optString("displayType"),
    description = optString("description").plainLedgerText(),
)

internal fun JSONObject.bagItems(): List<PointBagItem> = optJSONArray("list")?.mapObjects {
    PointBagItem(it.getString("code"), it.optLong("count"))
}.orEmpty()

internal fun JSONObject.failure(): AccountFailure = AccountFailure(
    kind = optString("kind", "internal"),
    code = stringOrNull("code"),
    status = intOrNull("status"),
    retryAfter = longOrNull("retryAfter"),
    sessionRetained = booleanOrNull("sessionRetained"),
    detail = stringOrNull("message"),
)

internal fun JSONObject.resultFailure(): AccountFailure? =
    if (optBoolean("ok", false)) null else optJSONObject("error")?.failure()

internal fun JSONObject.resultData(): JSONObject? =
    if (optBoolean("ok", false)) optJSONObject("data") else null

internal fun JSONObject.longOrNull(name: String): Long? = if (isNull(name)) null else optLong(name)

internal fun JSONObject.intOrNull(name: String): Int? = if (isNull(name)) null else optInt(name)

internal fun JSONObject.stringOrNull(name: String): String? =
    if (isNull(name)) null else optString(name).takeIf { it.isNotEmpty() }

private fun JSONObject.booleanOrNull(name: String): Boolean? = if (isNull(name)) null else optBoolean(name)

private val ledgerTagPattern = Regex("<[^>]*>")
private val ledgerSpacePattern = Regex("\\s+")

internal fun String.plainLedgerText(): String = replace(ledgerTagPattern, " ")
    .replace("&nbsp;", " ")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace(ledgerSpacePattern, " ")
    .trim()
