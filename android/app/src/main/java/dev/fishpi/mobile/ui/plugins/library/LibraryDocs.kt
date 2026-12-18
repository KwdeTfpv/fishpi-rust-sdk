package dev.fishpi.mobile.ui.plugins.library

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.nav.RouteBackEffect

private const val INDEX = "https://kwdetfpv.github.io/fishpi-rust-sdk/"
private fun inside(uri: Uri) = uri.scheme == "https" && uri.host == "kwdetfpv.github.io" && (uri.port == -1 || uri.port == 443) && uri.path.orEmpty().startsWith("/fishpi-rust-sdk/")

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun LibraryDocs(onBack: () -> Unit) {
    val context = LocalContext.current
    var view by remember { mutableStateOf<WebView?>(null) }
    var address by remember { mutableStateOf(INDEX) }
    var problem by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    fun browse(uri: Uri) {
        if (uri.scheme != "https" && uri.scheme != "http") { notice = "不支持此链接"; return }
        if (runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)) }.isFailure) notice = "未找到可打开此链接的浏览器"
    }
    fun home() {
        address = INDEX; notice = null; busy = true
        if (problem != null) { problem = null; return }
        view?.let { it.stopLoading(); it.loadUrl(INDEX) }
    }
    fun back() {
        val web = view
        if (web?.canGoBack() == true) { problem = null; notice = null; web.goBack() } else onBack()
    }
    RouteBackEffect(true, ::back)
    KitPageColumn(background = Kit.colors.bg) {
        KitTopBar("插件开发文档", ::back) {
            KitIconAction(KitIcons.MenuBook, "回到目录", ::home)
            KitIconAction(KitIcons.Globe, "在浏览器中打开", { browse(Uri.parse(address)) })
        }
        if (busy) KitProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
        notice?.let {
            Box(Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm)) {
                KitDismissibleMessage(it) { notice = null }
            }
        }
        val failure = problem
        if (failure != null) {
            Box(Modifier.fillMaxWidth().weight(1f).padding(Kit.sizes.page), contentAlignment = Alignment.TopCenter) {
                KitErrorCard("文档未能加载", failure, onRetry = { problem = null; busy = true })
            }
        } else {
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        view = this
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.javaScriptEnabled = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.setSupportMultipleWindows(false)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(web: WebView, request: WebResourceRequest): Boolean {
                                if (!request.isForMainFrame || inside(request.url)) return false
                                if (request.hasGesture()) browse(request.url) else notice = "文档外链接已拦截"
                                return true
                            }
                            override fun onPageStarted(web: WebView, url: String, icon: android.graphics.Bitmap?) {
                                if (!inside(Uri.parse(url))) { web.stopLoading(); problem = "仅能在此查看官方项目文档"; busy = false; return }
                                address = url; busy = true; problem = null
                            }
                            override fun doUpdateVisitedHistory(web: WebView, url: String, reload: Boolean) { if (inside(Uri.parse(url))) address = url }
                            override fun onPageFinished(web: WebView, url: String) { busy = false }
                            override fun onReceivedError(web: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (request.isForMainFrame) { busy = false; problem = error.description.toString().ifBlank { "连接失败，请检查网络" } }
                            }
                            override fun onReceivedHttpError(web: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                if (request.isForMainFrame) { busy = false; problem = "服务器返回 ${response.statusCode}" }
                            }
                        }
                        loadUrl(address)
                    }
                },
                onRelease = { web ->
                    web.stopLoading(); web.webViewClient = WebViewClient(); web.destroy()
                    if (view === web) view = null
                },
            )
        }
    }
}
