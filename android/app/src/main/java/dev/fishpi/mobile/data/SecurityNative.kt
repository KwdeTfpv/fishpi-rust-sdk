package dev.fishpi.mobile.data

import androidx.annotation.Keep
import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Keep
internal object SecurityNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun devices(owner: Long): String
    external fun revokeDevice(owner: Long, id: String): String
    external fun mfaStatus(owner: Long): String
    external fun beginMfa(owner: Long, key: String): String
    external fun discardMfa(owner: Long, key: String): String
    external fun prepareMfa(owner: Long, key: String, password: String, totp: String): String
    external fun enableMfa(owner: Long, key: String, code: String, password: String, totp: String): String
    external fun disableMfa(owner: Long, key: String, password: String, totp: String): String
}

internal data class SecurityDevice(val id: String, val label: String, val lastActiveAt: Long, val current: Boolean)

internal data class MfaPreparation(val secret: String, val otpauthUri: String, val expiresAt: Long)

internal class SecurityClient(private val handle: Long) {
    suspend fun devices(): List<SecurityDevice> = withContext(Dispatchers.IO) {
        accountData(SecurityNative.devices(handle)).getJSONArray("list").mapObjects {
            it.run { SecurityDevice(getString("id"), getString("label"), getLong("lastActiveAt"), getBoolean("current")) }
        }
    }

    suspend fun revoke(id: String) = withContext(Dispatchers.IO) {
        accountData(SecurityNative.revokeDevice(handle, id))
    }

    suspend fun mfaStatus(): Boolean = withContext(Dispatchers.IO) {
        accountData(SecurityNative.mfaStatus(handle)).getBoolean("enabled")
    }

    fun beginMfa(key: String) { accountData(SecurityNative.beginMfa(handle, key)) }

    fun discardMfa(key: String) { accountData(SecurityNative.discardMfa(handle, key)) }

    suspend fun prepareMfa(key: String, password: String, totp: String?): MfaPreparation = withContext(Dispatchers.IO) {
        accountData(SecurityNative.prepareMfa(handle, key, password, totp.orEmpty())).run {
            val expires = getLong("expiresAt").let { if (it in 1..9_999_999_999L) it * 1000 else it }
            MfaPreparation(getString("secret"), getString("otpauthUri"), expires)
        }
    }

    suspend fun enableMfa(key: String, code: String, password: String, totp: String?): Boolean = withContext(Dispatchers.IO) {
        accountData(SecurityNative.enableMfa(handle, key, code, password, totp.orEmpty())).getBoolean("enabled")
    }

    suspend fun disableMfa(key: String, password: String, totp: String?): Boolean = withContext(Dispatchers.IO) {
        accountData(SecurityNative.disableMfa(handle, key, password, totp.orEmpty())).getBoolean("enabled")
    }
}
