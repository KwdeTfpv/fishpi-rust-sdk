package dev.fishpi.mobile.data.account

import androidx.annotation.Keep
import org.json.JSONException
import org.json.JSONObject

@Keep
internal fun interface AccountEndObserver {
    fun onEnded(handle: Long)
}

internal object AccountNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun password(slot: CredentialSlot, name: String, password: String, mfa: String?, deviceId: String): String
    external fun restore(slot: CredentialSlot, expectedUserId: String): String
    external fun restoreDelegated(slot: CredentialSlot, expectedUserId: String): String
    external fun current(handle: Long): String
    external fun logout(handle: Long): String
    external fun isEnded(handle: Long): Boolean
    external fun watchEnd(handle: Long, observer: AccountEndObserver?): Boolean
    external fun release(handle: Long)
}

internal class AccountFailure(
    val kind: String,
    val code: String? = null,
    val status: Int? = null,
    val retryAfter: Long? = null,
    val sessionRetained: Boolean? = null,
    detail: String? = null,
) : Exception(detail?.takeIf { it.isNotBlank() } ?: code ?: kind)

internal fun JSONObject.toAccountFailure(): AccountFailure = AccountFailure(
    getString("kind"),
    takeUnless { it.isNull("code") }?.getString("code"),
    takeUnless { it.isNull("status") }?.getInt("status"),
    takeUnless { it.isNull("retryAfter") }?.getLong("retryAfter"),
    takeUnless { it.isNull("sessionRetained") }?.getBoolean("sessionRetained"),
    takeUnless { it.isNull("message") }?.getString("message"),
)

internal fun accountData(response: String): JSONObject = try {
    val envelope = JSONObject(response)
    if (!envelope.getBoolean("ok")) throw envelope.getJSONObject("error").toAccountFailure()
    envelope.getJSONObject("data")
} catch (_: JSONException) { throw AccountFailure("protocol") }
