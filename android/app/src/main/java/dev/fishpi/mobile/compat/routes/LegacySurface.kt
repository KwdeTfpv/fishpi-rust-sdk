package dev.fishpi.mobile.compat.routes

import android.app.Activity
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import dev.fishpi.mobile.FishPiNotificationHost
import dev.fishpi.mobile.ui.back.BackLayerController
import dev.fishpi.mobile.ui.back.LocalBackLayer
import dev.fishpi.mobile.ui.nav.LocalRouteBack
import dev.fishpi.mobile.ui.nav.RouteBack
import dev.fishpi.mobile.ui.overlay.LocalMediaOverlay
import dev.fishpi.mobile.ui.overlay.MediaOverlayController
import dev.fishpi.mobile.ui.overlay.MediaOverlayRequest

@Composable
internal fun LegacySurface(
    owner: Any = Unit,
    onBack: (() -> Unit)? = null,
    onOpenUser: (String) -> Unit,
    onOpenArticle: (String) -> Unit,
    onLocateRoomMessage: (String) -> Unit,
    content: @Composable (back: () -> Unit) -> Unit,
) {
    val backLayers = remember(owner) { BackLayerController() }
    val routeBack = remember(owner) { RouteBack() }
    val media = remember(owner) { MediaOverlayController() }
    val back = {
        when {
            media.request != null -> media.dismiss()
            routeBack.consume() -> Unit
            backLayers.dismissTop() -> Unit
            else -> onBack?.invoke() ?: Unit
        }
    }
    CompositionLocalProvider(
        dev.fishpi.mobile.compat.content.LocalContentNavigation provides dev.fishpi.mobile.compat.content.ContentNavigation(onOpenUser, onOpenArticle, onLocateRoomMessage),
        LocalBackLayer provides backLayers,
        LocalRouteBack provides routeBack,
        LocalMediaOverlay provides media,
        dev.fishpi.mobile.compat.content.LocalContentSources provides remember(owner) { dev.fishpi.mobile.compat.content.ContentSources() },
    ) {
        BackHandler(enabled = onBack != null || backLayers.hasEnabled || media.request != null, onBack = back)
        Box(Modifier.fillMaxSize()) {
            content(back)
            val request = media.request
            if (request != null) LegacyViewer(request, media::dismiss)
            FishPiNotificationHost()
        }
    }
}

@Composable
private fun LegacyViewer(request: MediaOverlayRequest, dismiss: () -> Unit) {
    BackHandler(onBack = dismiss)
    val view = LocalView.current
    DisposableEffect(view) {
        val activity = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
        val bars = activity?.let { WindowCompat.getInsetsController(it.window, view) }
        val lightStatus = bars?.isAppearanceLightStatusBars
        val lightNav = bars?.isAppearanceLightNavigationBars
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            lightStatus?.let { bars.isAppearanceLightStatusBars = it }
            lightNav?.let { bars.isAppearanceLightNavigationBars = it }
        }
    }
    key(request) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .pointerInput(request) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (request !is MediaOverlayRequest.Video) event.changes.forEach { it.consume() }
                        }
                    }
                }
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            dev.fishpi.mobile.ui.content.MediaDeck(request, dismiss)
        }
    }
}
