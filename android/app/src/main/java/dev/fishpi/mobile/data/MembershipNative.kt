package dev.fishpi.mobile.data

import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object MembershipNative {
    init {
        System.loadLibrary("fishpi_sdk")
    }

    external fun overview(owner: Long): String
    external fun history(owner: Long, page: Int): String
    external fun quote(owner: Long, levelId: String, coupon: String, key: String): String
    external fun confirm(owner: Long, levelId: String, coupon: String, points: Long, key: String): String
    external fun updateStyle(
        owner: Long,
        bold: Int,
        underline: Int,
        color: String,
        key: String,
    ): String
}

internal data class MemberBenefits(
    val bold: Boolean?,
    val underline: Boolean?,
    val color: String?,
    val autoCheckin: Boolean?,
    val checkinCard: Long?,
    val metal: Boolean?,
    val jointVip: Boolean?,
)

internal data class MemberStatus(
    val active: Boolean,
    val levelCode: String,
    val expiresAt: Long,
    val permanent: Boolean,
    val config: MemberBenefits,
)

internal data class MemberLevel(
    val id: String,
    val code: String,
    val name: String,
    val price: Long,
    val durationType: String,
    val durationValue: Long,
    val benefits: MemberBenefits,
)

internal data class MembershipOverview(
    val status: MemberStatus,
    val level: MemberLevel?,
    val levels: List<MemberLevel>,
    val history: PointLedgerPage,
)

internal data class MembershipQuote(
    val level: MemberLevel,
    val costPoints: Long,
    val coupon: String,
    val membership: MemberStatus?,
    val membershipError: AccountFailure?,
    val balance: Long?,
    val bag: List<PointBagItem>,
    val ledgerError: AccountFailure?,
)

internal data class MembershipReceipt(
    val id: String,
    val levelCode: String,
    val paidPoints: Long,
    val expiresAt: Long,
)

internal data class MembershipPurchase(
    val outcome: String,
    val level: MemberLevel?,
    val costPoints: Long?,
    val receipt: MembershipReceipt?,
    val failure: AccountFailure?,
)

internal data class MemberStyleEdit(
    val bold: Boolean?,
    val underline: Boolean?,
    val color: String?,
)

internal class MembershipAccount(private val handle: Long) {
    suspend fun overview(): MembershipOverview = withContext(Dispatchers.IO) {
        val data = accountData(MembershipNative.overview(handle))
        MembershipOverview(
            status = data.getJSONObject("membership").memberStatus(),
            level = data.optJSONObject("level")?.memberLevel(),
            levels = data.optJSONArray("levels")?.mapObjects { it.memberLevel() }.orEmpty(),
            history = data.getJSONObject("history").ledgerPage(),
        )
    }

    suspend fun history(page: Int): PointLedgerPage = withContext(Dispatchers.IO) {
        accountData(MembershipNative.history(handle, page)).ledgerPage()
    }

    suspend fun quote(levelId: String, coupon: String, key: String): MembershipQuote = withContext(Dispatchers.IO) {
        val data = accountData(MembershipNative.quote(handle, levelId, coupon, key))
        val ledger = data.optJSONObject("ledger")
        MembershipQuote(
            level = data.getJSONObject("level").memberLevel(),
            costPoints = data.getLong("costPoints"),
            coupon = coupon,
            membership = data.optJSONObject("membership")?.resultData()?.memberStatus(),
            membershipError = data.optJSONObject("membership")?.resultFailure(),
            balance = ledger?.resultData()?.ledgerPage()?.rows?.firstOrNull()?.balance,
            bag = data.optJSONObject("bag")?.resultData()?.bagItems().orEmpty(),
            ledgerError = ledger?.resultFailure(),
        )
    }

    suspend fun confirm(levelId: String, coupon: String, points: Long, key: String): MembershipPurchase =
        withContext(Dispatchers.IO) {
            val data = accountData(MembershipNative.confirm(handle, levelId, coupon, points, key))
            MembershipPurchase(
                outcome = data.getString("outcome"),
                level = data.optJSONObject("level")?.memberLevel(),
                costPoints = data.longOrNull("costPoints"),
                receipt = data.optJSONObject("receipt")?.let { receipt ->
                    MembershipReceipt(
                        id = receipt.getString("id"),
                        levelCode = receipt.getString("levelCode"),
                        paidPoints = receipt.getLong("paidPoints"),
                        expiresAt = receipt.getLong("expiresAt"),
                    )
                },
                failure = data.optJSONObject("failure")?.failure(),
            )
        }

    suspend fun updateStyle(
        bold: Boolean?,
        underline: Boolean?,
        color: String,
        key: String,
    ): MemberStyleEdit = withContext(Dispatchers.IO) {
        val data = accountData(
            MembershipNative.updateStyle(
                handle,
                bold?.toFlag() ?: -1,
                underline?.toFlag() ?: -1,
                color,
                key,
            ),
        )
        MemberStyleEdit(
            bold = data.booleanOrNullValue("bold"),
            underline = data.booleanOrNullValue("underline"),
            color = data.stringOrNull("color"),
        )
    }

    private fun Boolean.toFlag(): Int = if (this) 1 else 0
}

internal fun JSONObject.memberBenefits(): MemberBenefits = MemberBenefits(
    bold = booleanOrNullValue("bold"),
    underline = booleanOrNullValue("underline"),
    color = stringOrNull("color"),
    autoCheckin = booleanOrNullValue("autoCheckin"),
    checkinCard = longOrNull("checkinCard"),
    metal = booleanOrNullValue("metal"),
    jointVip = booleanOrNullValue("jointVip"),
)

internal fun JSONObject.memberStatus(): MemberStatus = MemberStatus(
    active = optBoolean("active"),
    levelCode = optString("levelCode"),
    expiresAt = optLong("expiresAt"),
    permanent = optBoolean("permanent"),
    config = optJSONObject("config")?.memberBenefits() ?: MemberBenefits(null, null, null, null, null, null, null),
)

internal fun JSONObject.memberLevel(): MemberLevel = MemberLevel(
    id = getString("id"),
    code = getString("code"),
    name = getString("name"),
    price = getLong("price"),
    durationType = optString("durationType"),
    durationValue = optLong("durationValue"),
    benefits = optJSONObject("benefits")?.memberBenefits() ?: MemberBenefits(null, null, null, null, null, null, null),
)

private fun JSONObject.booleanOrNullValue(name: String): Boolean? = if (isNull(name)) null else optBoolean(name)
