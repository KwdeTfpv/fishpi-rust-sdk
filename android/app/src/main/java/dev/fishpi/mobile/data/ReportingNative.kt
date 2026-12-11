package dev.fishpi.mobile.data

import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal object ReportingNative {
    init {
        System.loadLibrary("fishpi_sdk")
    }

    external fun options(owner: Long): String
    external fun submit(owner: Long, key: String, targetType: Int, targetId: String, reason: Int, memo: String): String
}

internal data class ReportReason(val reason: Int, val label: String)

internal data class ReportTargetOption(val type: Int, val label: String, val reasons: List<ReportReason>)

private fun reasons(array: JSONArray?): List<ReportReason> {
    if (array == null) return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        ReportReason(item.optInt("reason"), item.optString("label"))
    }
}

internal class Reporting(private val handle: Long) {
    suspend fun options(): List<ReportTargetOption> = withContext(Dispatchers.IO) {
        val targets = accountData(ReportingNative.options(handle)).optJSONArray("targets") ?: JSONArray()
        (0 until targets.length()).mapNotNull { index ->
            val item = targets.optJSONObject(index) ?: return@mapNotNull null
            ReportTargetOption(item.optInt("type"), item.optString("label"), reasons(item.optJSONArray("reasons")))
        }
    }

    suspend fun submit(key: String, targetType: Int, targetId: String, reason: Int, memo: String): String =
        withContext(Dispatchers.IO) {
            accountData(ReportingNative.submit(handle, key, targetType, targetId, reason, memo)).optString("id")
        }
}
