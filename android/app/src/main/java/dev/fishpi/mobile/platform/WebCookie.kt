package dev.fishpi.mobile.platform

internal data class WebCookie(
    val name: String,
    val value: String,
    val path: String = "/",
    val secure: Boolean = true,
)

internal sealed interface WebsiteRefreshOutcome {
    data class Success(val accessToken: String, val cookies: List<WebCookie>) : WebsiteRefreshOutcome
    object Unauthorized : WebsiteRefreshOutcome
    object Unavailable : WebsiteRefreshOutcome
}

internal sealed interface WebsiteLogoutOutcome {
    object Done : WebsiteLogoutOutcome
    object Unavailable : WebsiteLogoutOutcome
}

internal object WebsiteAuthBridge {
    @Volatile
    var refresh: (() -> WebsiteRefreshOutcome)? = null

    @Volatile
    var logout: (() -> WebsiteLogoutOutcome)? = null
}

internal object WebsiteCookies {
    @Volatile
    var current: List<WebCookie> = emptyList()
}
