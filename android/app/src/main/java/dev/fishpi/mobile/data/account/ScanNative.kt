package dev.fishpi.mobile.data.account

import androidx.annotation.Keep

@Keep
internal object ScanNative {
    init { System.loadLibrary("fishpi_sdk") }

    external fun openApp(payload: String): String
    external fun claim(flow: Long): String
    external fun appStatus(flow: Long): String
    external fun confirmAccount(flow: Long, reviewed: String): String
    external fun denyApp(flow: Long): String
    external fun exchange(flow: Long, slot: CredentialSlot): String

    external fun openWebsite(owner: Long): String
    external fun createRequest(owner: Long, flow: Long): String
    external fun websiteStatus(owner: Long, flow: Long): String
    external fun websiteDecision(owner: Long, flow: Long, approve: Boolean): String
    external fun close(flow: Long, issuer: Boolean)
}
