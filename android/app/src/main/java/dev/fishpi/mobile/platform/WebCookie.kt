package dev.fishpi.mobile.platform

internal data class WebCookie(val name: String, val value: String)

internal object WebsiteCookies {
    @Volatile
    var current: List<WebCookie> = emptyList()
}
