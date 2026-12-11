package dev.fishpi.mobile.data

import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.accountData

internal object ExtensionStoreNative {
    init {
        System.loadLibrary("fishpi_sdk")
    }

    external fun accessToken(handle: Long): String
}

internal fun extensionStoreAccessToken(handle: Long): String = try {
    accountData(ExtensionStoreNative.accessToken(handle)).getString("accessToken")
} catch (failure: AccountFailure) {
    throw IllegalStateException(failure.message ?: "摸鱼派登录已失效", failure)
}
