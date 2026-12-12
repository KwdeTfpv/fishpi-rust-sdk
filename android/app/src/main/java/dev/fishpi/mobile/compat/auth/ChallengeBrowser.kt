package dev.fishpi.mobile.compat.auth

import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject

private const val gateway = "https://appassets.androidplatform.net/fishpi/captcha.html"
private const val captchaResult = "fishpi:geetest-result"
private const val captchaError = "fishpi:geetest-error"
private const val captchaReady = "fishpi:geetest-ready"
private const val captchaClosed = "fishpi:geetest-closed"

private fun captchaProof(raw: String?): String? {
    if (raw.isNullOrBlank() || raw.length > 32768) return null
    return runCatching {
        val payload = JSONObject(raw)
        val proof = JSONObject()
        for (key in listOf("lot_number", "captcha_output", "pass_token", "gen_time")) {
            val value = payload.opt(key) as? String ?: return null
            if (value.isEmpty()) return null
            proof.put(key, value)
        }
        proof.toString().takeIf { it.toByteArray(Charsets.UTF_8).size <= 4096 }
    }.getOrNull()
}

@Composable
internal fun ChallengeBrowser(
    modifier: Modifier,
    captchaId: String,
    result: (String) -> Unit,
    fail: (String) -> Unit,
    loading: (Boolean) -> Unit,
    ready: () -> Unit = {},
    closed: () -> Unit = {},
    product: String = "float",
) {
    val context = LocalContext.current
    val browser = remember(context, captchaId) { try { WebView(context) } catch (_: RuntimeException) { null } }
    val done by rememberUpdatedState(result)
    val error by rememberUpdatedState(fail)
    val progress by rememberUpdatedState(loading)
    val shown by rememberUpdatedState(ready)
    val dismissed by rememberUpdatedState(closed)
    if (browser == null) {
        LaunchedEffect(Unit) { progress(false); error("无法启动验证页，请启用或更新系统 WebView 后重试。") }
        return
    }
    AndroidView({ browser }, modifier)
    DisposableEffect(browser) {
        var alive = true
        var finished = false
        var started = false
        var readySent = false
        var rendererGone = false
        fun reject(reason: String) {
            if (alive && !finished) { finished = true; progress(false); error(reason) }
        }
        with(browser.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            saveFormData = false
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(browser, true)
        browser.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage) = true
            override fun onJsPrompt(view: WebView, url: String?, message: String?, defaultValue: String?, response: JsPromptResult): Boolean {
                response.confirm("")
                if (!alive || finished || url != gateway || view.url != gateway) return true
                when (message) {
                    captchaReady -> if (!finished && !readySent) { readySent = true; shown() }
                    captchaClosed -> if (!finished) { finished = true; progress(false); dismissed() }
                    captchaResult -> {
                        val proof = captchaProof(defaultValue)
                        if (proof == null) reject("没有收到完整的极验结果，请重新验证。")
                        else { finished = true; progress(false); done(proof) }
                    }
                    captchaError -> reject("极验组件加载或验证失败，请检查网络后重试。")
                }
                return true
            }
        }
        browser.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (!request.isForMainFrame) return super.shouldInterceptRequest(view, request)
                if (request.method != "GET" || request.url.toString() != gateway)
                    return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), null)
                return runCatching { WebResourceResponse("text/html", "utf-8", context.assets.open("captcha_gateway.html")) }
                    .getOrElse { WebResourceResponse("text/plain", "utf-8", 503, "Unavailable", emptyMap(), null) }
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return request.url.scheme !in setOf("https", "about", "data")
                if (request.url.toString() == gateway) return false
                reject("验证页试图离开当前流程，已停止。")
                return true
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, e: WebResourceError) {
                if (request.isForMainFrame) reject("验证页加载失败，请检查网络后重试。")
            }
            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, e: WebResourceResponse) {
                if (request.isForMainFrame) reject("验证服务暂不可用，请重试。")
            }
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, e: android.net.http.SslError) {
                handler.cancel(); reject("无法确认验证服务的安全连接。")
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                rendererGone = true
                reject("验证组件已停止，请重新加载。")
                return true
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (!alive || finished || started) return
                if (url != gateway || view.url != gateway) { reject("验证页来源不正确。"); return }
                started = true
                progress(false)
                view.evaluateJavascript("(function(){window.AndroidCaptcha={onResult:r=>prompt('$captchaResult',String(r)),onFailed:()=>prompt('$captchaError',''),onReady:()=>prompt('$captchaReady',''),onClosed:()=>prompt('$captchaClosed','')};try{startGeetest(${JSONObject.quote(captchaId)},${JSONObject.quote(product)});}catch(e){window.AndroidCaptcha.onFailed();}})();", null)
            }
        }
        progress(true)
        browser.loadUrl(gateway)
        onDispose {
            alive = false
            (browser.parent as? ViewGroup)?.removeView(browser)
            if (!rendererGone) {
                browser.stopLoading()
                browser.webViewClient = WebViewClient()
                browser.webChromeClient = null
                browser.removeAllViews()
            }
            browser.destroy()
        }
    }
}
