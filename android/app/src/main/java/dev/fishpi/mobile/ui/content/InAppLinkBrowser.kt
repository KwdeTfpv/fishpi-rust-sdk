package dev.fishpi.mobile.ui.content

import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.FishPiTheme
import dev.fishpi.mobile.platform.BrowserProblem
import dev.fishpi.mobile.platform.BrowserViewState
import dev.fishpi.mobile.platform.RestrictedWebBrowser
import dev.fishpi.mobile.platform.absoluteBrowserUrl
import dev.fishpi.mobile.platform.openInExternalBrowser
import dev.fishpi.mobile.shared.message.copyToClipboard
import dev.fishpi.mobile.ui.components.FishPiFullScreenDialog
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitBackground
import dev.fishpi.mobile.ui.kit.KitDropdownItem
import dev.fishpi.mobile.ui.kit.KitDropdownMenu
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitRadius
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.compactLinkAddress

@Composable
internal fun InAppLinkBrowser(url: String, onDismiss: () -> Unit) {
    val address = remember(url) { absoluteBrowserUrl(url) }
    var state by remember(url) { mutableStateOf(BrowserViewState(address, loading = address != null)) }
    var pendingDownload by remember(url) { mutableStateOf<String?>(null) }
    val browser = remember(url) {
        RestrictedWebBrowser(address, onState = { state = it }, onDownload = { pendingDownload = it })
    }
    val goBack = { if (!browser.back()) onDismiss() }
    FishPiFullScreenDialog(onDismissRequest = goBack) {
        val context = LocalContext.current
        val owner = LocalLifecycleOwner.current
        val lifecycle = owner.lifecycle
        DisposableEffect(lifecycle, browser) {
            fun sync() = browser.setResumed(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
            val observer = LifecycleEventObserver { _, _ -> sync() }
            lifecycle.addObserver(observer)
            sync()
            onDispose {
                lifecycle.removeObserver(observer)
                browser.setResumed(false)
            }
        }
        val copyAddress: (() -> Unit)? = state.address?.let { shown ->
            {
                context.copyToClipboard("网页地址", shown)
                FishPiNotifier.success("已复制网页地址")
            }
        }
        Box(Modifier.fillMaxSize()) {
            KitBackground(Modifier.fillMaxSize(), decorated = false) {}
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                var menuOpen by remember(url) { mutableStateOf(false) }
                Column(Modifier.fillMaxWidth().background(FishPiTheme.surface)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = KitSpacing.xs, vertical = KitSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs),
                        ) {
                            KitIconAction(
                                KitIcons.ArrowBendUpLeft,
                                "返回",
                                onClick = goBack,
                                modifier = Modifier.heightIn(min = KitSpacing.touch),
                            )
                            BrowserAddressField(state.address, copyAddress, Modifier.weight(1f))
                            KitIconAction(
                                KitIcons.Refresh,
                                "刷新网页",
                                onClick = browser::reload,
                                modifier = Modifier.heightIn(min = KitSpacing.touch),
                                enabled = state.address != null,
                            )
                            Box {
                                KitIconAction(
                                    KitIcons.MoreHoriz,
                                    "更多",
                                    onClick = { menuOpen = true },
                                    modifier = Modifier.heightIn(min = KitSpacing.touch),
                                )
                                KitDropdownMenu(menuOpen, { menuOpen = false }) {
                                    KitDropdownItem(
                                        "在浏览器打开",
                                        {
                                            menuOpen = false
                                            state.address?.let { if (!openInExternalBrowser(context, it)) FishPiNotifier.error("没有可用的外部浏览器") }
                                        },
                                        enabled = state.address != null,
                                        leadingIcon = KitIcons.ArrowSquareOut,
                                    )
                                    KitDropdownItem(
                                        "复制网页地址",
                                        {
                                            menuOpen = false
                                            copyAddress?.invoke()
                                        },
                                        enabled = copyAddress != null,
                                        leadingIcon = KitIcons.Link,
                                    )
                                    KitDropdownItem(
                                        "关闭网页",
                                        { menuOpen = false; onDismiss() },
                                        leadingIcon = KitIcons.Close,
                                    )
                                }
                            }
                        }
                        KitHairline()
                    }
                    Box(Modifier.fillMaxWidth().height(2.dp)) {
                        if (state.loading) {
                            dev.fishpi.mobile.ui.kit.KitProgressBar(
                                progress = null,
                                modifier = Modifier.fillMaxSize().semantics { contentDescription = "正在加载网页" },
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (address != null) {
                            key(browser) {
                                AndroidView(
                                    factory = { FrameLayout(it).apply { browser.attach(this) } },
                                    modifier = Modifier.fillMaxSize(),
                                    onRelease = { browser.release() },
                                    update = {},
                                )
                            }
                        }
                        val problem = if (address == null) BrowserProblem.Invalid else state.problem
                        if (problem != null) {
                            Column(
                                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Kit.sizes.page),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                KitEmpty(
                                    title = problem.title,
                                    detail = problem.detail,
                                    actionLabel = if (problem.retryable) "重试" else null,
                                    onAction = if (problem.retryable) browser::retry else null,
                                )
                            }
                        }
                    }
                }
            }
        }
    pendingDownload?.let { file ->
        FileDownloadDialog(url = file, onDismiss = { pendingDownload = null })
    }
    }

private val BrowserProblem.title: String
    get() = when (this) {
        BrowserProblem.Invalid -> "不支持的链接"
        BrowserProblem.Network -> "网页加载失败"
        BrowserProblem.Certificate -> "无法验证网站证书"
        BrowserProblem.Unsafe -> "该网页已被拦截"
        BrowserProblem.Renderer -> "网页意外关闭"
        BrowserProblem.Unavailable -> "网页组件不可用"
    }

private val BrowserProblem.detail: String
    get() = when (this) {
        BrowserProblem.Invalid -> "仅支持有效的 HTTP 和 HTTPS 网址。"
        BrowserProblem.Network -> "请检查网络连接后重试。"
        BrowserProblem.Certificate -> "为保护连接安全，已停止加载。"
        BrowserProblem.Unsafe -> "系统检测到此页面可能不安全。"
        BrowserProblem.Renderer -> "可以重试打开此网页，或返回原来的页面。"
        BrowserProblem.Unavailable -> "请确认设备上的 Android System WebView 可用。"
    }

@Composable
private fun BrowserAddressField(address: String?, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(KitRadius.control)
    Row(
        modifier
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(Kit.colors.surface)
            .border(1.dp, Kit.colors.outline, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = KitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(KitIcons.Globe, contentDescription = null, modifier = Modifier.size(14.dp), tint = Kit.colors.muted)
        Spacer(Modifier.width(KitSpacing.xs))
        Text(
            text = address?.let(::compactLinkAddress) ?: "不支持的地址",
            style = MaterialTheme.typography.bodySmall,
            color = if (address != null) Kit.colors.text else Kit.colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
