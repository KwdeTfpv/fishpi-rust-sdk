package dev.fishpi.mobile.data

import android.content.Context
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.AccountRepository
import dev.fishpi.mobile.data.account.accountData
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

internal class Reporting(private val handle: Long, private val context: Context) {
    private companion object { val submissions = Mutex() }
    private fun owner() = AccountRepository.get(context).accounts.value.current
        ?.takeIf { it.handle == handle && handle > 0 }?.user?.userId?.takeIf { it.isNotBlank() }
        ?: throw AccountFailure("expired")

    suspend fun options(): List<ReportTargetOption> = withContext(Dispatchers.IO) {
        val targets = accountData(ReportingNative.options(handle)).optJSONArray("targets") ?: JSONArray()
        (0 until targets.length()).mapNotNull { index ->
            val item = targets.optJSONObject(index) ?: return@mapNotNull null
            ReportTargetOption(item.optInt("type"), item.optString("label"), reasons(item.optJSONArray("reasons")))
        }
    }

    suspend fun submit(targetType: Int, targetId: String, reason: Int, memo: String): String =
        withContext(Dispatchers.IO) {
            val account = owner()
            val note = memo.trim()
            val intent = JSONArray(listOf(account, targetType, targetId, reason, note)).toString()
            val fingerprint = MessageDigest.getInstance("SHA-256").digest(intent.toByteArray())
                .joinToString("") { "%02x".format(it) }
            val prefs = context.getSharedPreferences("pending-reports", Context.MODE_PRIVATE)
            val key = submissions.withLock {
                val saved = prefs.getString(fingerprint, null) ?: UUID.randomUUID().toString()
                check(prefs.edit().putString(fingerprint, saved).commit()) { "无法保存举报请求，未提交" }
                saved
            }
            currentCoroutineContext().ensureActive()
            if (owner() != account) throw AccountFailure("expired")
            val data = accountData(ReportingNative.submit(handle, key, targetType, targetId, reason, note))
            if (data.isNull("id") || data.optString("id").isBlank()) throw AccountFailure("protocol")
            submissions.withLock {
                if (prefs.getString(fingerprint, null) == key) prefs.edit().remove(fingerprint).commit()
            }
            data.getString("id")
        }
}
