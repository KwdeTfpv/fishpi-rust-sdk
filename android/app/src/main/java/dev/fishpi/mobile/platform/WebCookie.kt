package dev.fishpi.mobile.platform

import android.webkit.CookieManager
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val websiteHosts = setOf("fishpi.cn", "new.fishpi.cn")

internal fun isWebsiteOrigin(address: String): Boolean {
    val url = absoluteBrowserUrl(address)?.toHttpUrlOrNull() ?: return false
    return url.isHttps && url.port == 443 && url.host in websiteHosts
}

internal fun clearWebsiteLogin() {
    val manager = CookieManager.getInstance()
    for (host in websiteHosts) {
        val origin = "https://$host"
        for (path in listOf("/", "/api/v3/auth", "/api/v3/auth/refresh", "/api/v3/auth/logout")) {
            for (name in listOf("fp_v3_refresh", "sym-ce", "fp_v3_logout")) {
                manager.setCookie("$origin$path", "$name=; Max-Age=0; Path=$path; Secure")
            }
        }
    }
    manager.flush()
}
