package dev.fishpi.mobile.data

import androidx.annotation.Keep
import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Keep
internal object AccountSettingsNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun requestEmailVerification(owner: Long, email: String, password: String, totp: String, captcha: String): String
    external fun confirmEmail(owner: Long, email: String, password: String, totp: String, code: String): String
    external fun changePassword(owner: Long, password: String, totp: String, newPassword: String): String
}

internal data class EmailVerificationWindow(val target: String, val expiresInSeconds: Long)

internal class AccountSettingsClient(private val handle: Long) {
    suspend fun requestEmailVerification(email: String, password: String, totp: String?, captcha: String): EmailVerificationWindow = withContext(Dispatchers.IO) {
        accountData(AccountSettingsNative.requestEmailVerification(handle, email.trim(), password, totp.orEmpty(), captcha)).run {
            EmailVerificationWindow(getString("target"), getLong("expiresIn"))
        }
    }

    suspend fun confirmEmail(email: String, password: String, totp: String?, code: String): String = withContext(Dispatchers.IO) {
        accountData(AccountSettingsNative.confirmEmail(handle, email.trim(), password, totp.orEmpty(), code.trim())).getString("target")
    }

    suspend fun changePassword(password: String, totp: String?, newPassword: String) = withContext(Dispatchers.IO) {
        accountData(AccountSettingsNative.changePassword(handle, password, totp.orEmpty(), newPassword))
    }
}
