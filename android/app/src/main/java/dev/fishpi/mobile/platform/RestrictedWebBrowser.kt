package dev.fishpi.mobile.platform

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.view.View
import android.webkit.ClientCertRequest
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SafeBrowsingResponse
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.ByteArrayInputStream

internal fun absoluteBrowserUrl(raw: String): String? {
    val text = raw.trim()
    if (!text.startsWith("http://", ignoreCase = true) && !text.startsWith("https://", ignoreCase = true)) return null
    if (text.any { it.isWhitespace() || it.code < 32 || it.code in 0x7f..0x9f || it.code in 0x202a..0x202e || it.code in 0x2066..0x2069 || it == '\\' }) return null
    val authority = text.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }
    if (authority.isEmpty() || '@' in authority || authority.endsWith(':')) return null
    return text.toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() }?.toString()
}

internal fun openInExternalBrowser(context: Context, address: String): Boolean {
    val url = absoluteBrowserUrl(address) ?: return false
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        selector = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
    }
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

internal enum class BrowserProblem(val retryable: Boolean) {
    Invalid(false), Network(true), Certificate(true), Unsafe(false), Renderer(true), Unavailable(true),
}

private val FishPiCookieHosts = listOf("fishpi.cn", "new.fishpi.cn")

private fun isFishPiBrowserHost(host: String?): Boolean {
    val name = host?.lowercase().orEmpty()
    return name == "fishpi.cn" || name.endsWith(".fishpi.cn")
}

internal data class BrowserViewState(
    val address: String?,
    val loading: Boolean,
    val problem: BrowserProblem? = null,
)

internal class RestrictedWebBrowser(
    private val initialUrl: String?,
    private val onState: (BrowserViewState) -> Unit,
    private val onDownload: (String) -> Unit = {},
) {
    private var frame: FrameLayout? = null
    private var webView: WebView? = null
    private var current: String? = null
    private var pending: String? = null
    private var state = BrowserViewState(initialUrl, loading = initialUrl != null)
    private var resumed = false
    private var scriptAllowed: Boolean? = null

    fun attach(container: FrameLayout) {
        frame = container
        initialUrl?.let(::load)
    }

    fun setResumed(value: Boolean) {
        if (resumed == value) return
        resumed = value
        webView?.let { if (value) it.onResume() else it.onPause() }
    }

    fun back(): Boolean {
        val view = webView ?: return false
        val history = view.copyBackForwardList()
        val displayed = current
        if (state.problem != null && displayed != null &&
            (displayed != state.address || state.problem == BrowserProblem.Invalid) &&
            history.currentItem?.url?.let(::absoluteBrowserUrl) == displayed
        ) {
            view.visibility = View.VISIBLE
            publish(BrowserViewState(displayed, loading = false))
            return true
        }
        if (state.loading && displayed != null && pending != null && pending != displayed &&
            history.currentItem?.url?.let(::absoluteBrowserUrl) == displayed
        ) {
            view.stopLoading()
            pending = null
            view.visibility = View.VISIBLE
            publish(BrowserViewState(displayed, loading = false))
            return true
        }
        val previous = (history.currentIndex - 1 downTo 0).firstNotNullOfOrNull { index ->
            history.getItemAtIndex(index)?.url?.let(::absoluteBrowserUrl)?.let { index to it }
        } ?: return false
        view.stopLoading()
        val sameDocument = state.problem == null && displayed != null && displayed.substringBefore('#') == previous.second.substringBefore('#')
        pending = previous.second.takeUnless { sameDocument }
        publish(BrowserViewState(displayed ?: previous.second, loading = !sameDocument))
        view.goBackOrForward(previous.first - history.currentIndex)
        return true
    }

    fun retry() {
        if (state.problem?.retryable == true) state.address?.let(::load)
    }

    fun reload() {
        val target = state.address ?: current ?: initialUrl ?: return
        if (state.loading) webView?.stopLoading()
        load(target)
    }

    fun release() {
        webView?.let { remove(it, rendererGone = false) }
        frame = null
    }

    private fun publish(next: BrowserViewState) {
        if (state == next) return
        state = next
        onState(next)
    }

    private fun load(url: String) {
        val container = frame ?: return
        val target = absoluteBrowserUrl(url) ?: return
        val view = webView ?: createView(container) ?: run {
            fail(BrowserProblem.Unavailable, target)
            return
        }
        pending = target
        publish(BrowserViewState(current ?: target, loading = true))
        applySitePolicy(view, target)
        installCookies()
        view.loadUrl(target)
    }

    private fun applySitePolicy(view: WebView, url: String) {
        val allowed = isFishPiBrowserHost(url.toHttpUrlOrNull()?.host)
        if (scriptAllowed == allowed) return
        scriptAllowed = allowed
        view.settings.apply {
            domStorageEnabled = allowed
            javaScriptEnabled = allowed
        }
    }

    private fun installCookies(jar: List<WebCookie> = WebsiteCookies.current) {
        val manager = CookieManager.getInstance()
        manager.setAcceptCookie(true)
        clearCookie(manager, "fp_v3_refresh")
        for (cookie in jar) {
            if (cookie.name.isBlank() || cookie.name == "fp_v3_refresh") continue
            val path = cookie.path.ifBlank { "/" }
            val suffix = if (cookie.secure) "; Path=$path; Secure" else "; Path=$path"
            for (host in FishPiCookieHosts) {
                manager.setCookie("https://$host/", "${cookie.name}=${cookie.value}$suffix")
            }
        }
        manager.flush()
    }

    private fun clearCookie(manager: CookieManager, name: String) {
        for (host in FishPiCookieHosts) {
            for (path in listOf("/", "/api/v3/auth")) {
                manager.setCookie(
                    "https://$host/",
                    "$name=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=$path; Secure",
                )
            }
        }
    }

    private fun clearAuthCookies(jar: List<WebCookie> = WebsiteCookies.current) {
        val manager = CookieManager.getInstance()
        manager.setAcceptCookie(true)
        val names = (jar.map { it.name } + listOf("fp_v3_refresh", "sym-ce", "fp_v3_logout"))
            .filter { it.isNotBlank() }
            .toSet()
        for (name in names) clearCookie(manager, name)
        manager.flush()
    }

    private fun corsHeaders(origin: String?): Map<String, String> {
        val url = origin?.toHttpUrlOrNull() ?: return emptyMap()
        if (url.scheme != "https" || url.port != 443 || !isFishPiBrowserHost(url.host)) return emptyMap()
        return mapOf(
            "Access-Control-Allow-Origin" to origin,
            "Access-Control-Allow-Credentials" to "true",
            "Vary" to "Origin",
        )
    }

    private fun jsonResponse(
        status: Int,
        code: Int,
        origin: String?,
        message: String? = null,
        data: JSONObject? = null,
    ): WebResourceResponse {
        val body = JSONObject().apply {
            put("code", code)
            if (message != null) put("msg", message)
            if (data != null) put("data", data)
        }.toString()
        val reason = when (status) {
            200 -> "OK"
            401 -> "Unauthorized"
            409 -> "Conflict"
            503 -> "Service Unavailable"
            else -> "Error"
        }
        return WebResourceResponse(
            "application/json",
            "utf-8",
            status,
            reason,
            corsHeaders(origin) + ("Cache-Control" to "no-store"),
            ByteArrayInputStream(body.toByteArray(Charsets.UTF_8)),
        )
    }

    private fun interceptAuth(uri: Uri, method: String, headers: Map<String, String>): WebResourceResponse? {
        if (!isFishPiBrowserHost(uri.host)) return null
        if (!method.equals("POST", ignoreCase = true)) return null
        val origin = headers.entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value
        return when (uri.path) {
            "/api/v3/auth/refresh" -> when (val handler = WebsiteAuthBridge.refresh) {
                null -> jsonResponse(503, 503, origin, "登录状态暂不可用")
                else -> when (val outcome = handler()) {
                    is WebsiteRefreshOutcome.Success -> {
                        installCookies(outcome.cookies)
                        jsonResponse(200, 0, origin, data = JSONObject().put("accessToken", outcome.accessToken))
                    }
                    WebsiteRefreshOutcome.Unauthorized -> {
                        clearCookie(CookieManager.getInstance(), "fp_v3_refresh")
                        jsonResponse(401, 401, origin, "登录状态已失效")
                    }
                    WebsiteRefreshOutcome.Unavailable -> jsonResponse(503, 503, origin, "登录状态暂不可用")
                }
            }
            "/api/v3/auth/logout" -> when (val handler = WebsiteAuthBridge.logout) {
                null -> jsonResponse(503, 503, origin, "登录状态暂不可用")
                else -> when (handler()) {
                    WebsiteLogoutOutcome.Done -> {
                        clearAuthCookies()
                        jsonResponse(200, 0, origin, data = JSONObject())
                    }
                    WebsiteLogoutOutcome.Unavailable -> jsonResponse(503, 503, origin, "退出暂未完成，请重试")
                }
            }
            "/api/v3/auth/login" -> jsonResponse(409, 409, origin, "请返回应用登录")
            else -> null
        }
    }

    private fun fail(problem: BrowserProblem, address: String?) {
        webView?.visibility = View.INVISIBLE
        pending = null
        publish(BrowserViewState(address ?: current ?: initialUrl, loading = false, problem = problem))
    }

    private fun remove(view: WebView, rendererGone: Boolean) {
        if (view !== webView) return
        webView = null
        scriptAllowed = null
        frame?.removeView(view)
        if (!rendererGone) view.stopLoading()
        view.destroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    private fun createView(container: FrameLayout): WebView? {
        val view = try {
            WebView(container.context)
        } catch (_: RuntimeException) {
            return null
        }
        webView = view
        view.settings.apply {
            javaScriptEnabled = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            allowFileAccess = false
            allowContentAccess = false
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            domStorageEnabled = false
            setGeolocationEnabled(false)
            safeBrowsingEnabled = true
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        view.visibility = View.INVISIBLE
        view.webViewClient = browserClient()
        view.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
        }
        view.setDownloadListener { url, _, _, _, _ ->
            if (view === webView) {
                val download = url?.let(::absoluteBrowserUrl)
                if (download != null) onDownload(download) else fail(BrowserProblem.Invalid, url)
            }
        }
        container.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        if (!resumed) view.onPause()
        return view
    }

    private fun browserClient() = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (view !== webView) return true
            val address = absoluteBrowserUrl(request.url.toString())
            if (address == null) {
                if (request.isForMainFrame) {
                    view.stopLoading()
                    fail(BrowserProblem.Invalid, current)
                }
                return true
            }
            if (request.isForMainFrame && hasDownloadableExtension(address)) {
                onDownload(address)
                return true
            }
            return false
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val uri = request.url
            val allowedScheme = uri.scheme.equals("https", ignoreCase = true) || uri.scheme.equals("http", ignoreCase = true)
            if (!allowedScheme || uri.encodedUserInfo != null || (request.isForMainFrame && absoluteBrowserUrl(uri.toString()) == null)) {
                return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), byteArrayOf().inputStream())
            }
            return interceptAuth(uri, request.method, request.requestHeaders)
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (view !== webView) return
            val address = absoluteBrowserUrl(url)
            if (address == null) {
                view.stopLoading()
                fail(BrowserProblem.Invalid, current)
                return
            }
            pending = address
            applySitePolicy(view, address)
            publish(BrowserViewState(current ?: address, loading = true))
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            if (view !== webView || state.problem != null) return
            val address = absoluteBrowserUrl(url) ?: return
            if (pending != null && pending != address) return
            current = address
            view.visibility = View.VISIBLE
            publish(BrowserViewState(address, loading = state.loading))
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (view !== webView || state.loading || state.problem != null) return
            val address = absoluteBrowserUrl(url) ?: return
            current = address
            view.visibility = View.VISIBLE
            publish(BrowserViewState(address, loading = false))
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (view !== webView || state.problem != null) return
            val address = absoluteBrowserUrl(url) ?: return
            if (pending != null && pending != address) return
            pending = null
            current = address
            view.visibility = View.VISIBLE
            publish(BrowserViewState(address, loading = false))
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) reportFailure(view, BrowserProblem.Network, request.url.toString())
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            if (request.isForMainFrame) reportFailure(view, BrowserProblem.Network, request.url.toString())
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            if (absoluteBrowserUrl(error.url) == pending) reportFailure(view, BrowserProblem.Certificate, error.url)
        }

        override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String) = handler.cancel()

        override fun onReceivedClientCertRequest(view: WebView, request: ClientCertRequest) = request.ignore()

        @TargetApi(27)
        override fun onSafeBrowsingHit(view: WebView, request: WebResourceRequest, threatType: Int, response: SafeBrowsingResponse) {
            response.backToSafety(false)
            if (request.isForMainFrame) reportFailure(view, BrowserProblem.Unsafe, request.url.toString())
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view === webView) {
                val retryAddress = pending ?: current ?: state.address
                remove(view, rendererGone = true)
                current = null
                fail(BrowserProblem.Renderer, retryAddress)
            }
            return true
        }
    }

    private fun reportFailure(view: WebView, problem: BrowserProblem, raw: String) {
        if (view !== webView || state.problem != null) return
        val address = absoluteBrowserUrl(raw) ?: return
        if (!state.loading && current != address && state.address != address) return
        fail(problem, address)
    }
}
