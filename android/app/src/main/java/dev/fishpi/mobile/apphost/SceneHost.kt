package dev.fishpi.mobile.apphost

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import dev.fishpi.mobile.FishPiTheme
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.components.fishPiChatWallpaper
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.shell.HomeLayout
import dev.fishpi.mobile.ui.shell.LocalHomeLayout
import dev.fishpi.mobile.ui.shell.LocalSelectLayout

internal enum class SceneBackdrop { Room, Global }

@Composable
internal fun SceneHost(appearance: AppearanceHost, backdrop: SceneBackdrop, content: @Composable () -> Unit) {
    val bindings = appearance.layouts
    val c = bindings.layout == HomeLayout.C
    val room = backdrop == SceneBackdrop.Room
    val appImage = if (backdrop == SceneBackdrop.Global) appearance.appImage else null
    CompositionLocalProvider(
        LocalHomeLayout provides bindings.layout,
        LocalSelectLayout provides { bindings.choose(next = it) },
        LocalGlobalWallpaper provides (appImage != null),
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                if (c) Box(Modifier.fillMaxSize().background(FishPiTheme.background)) else KitBackground(
                    Modifier.fillMaxSize(),
                    decorated = !room,
                ) {}
                if (!c && !room) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsTopHeight(WindowInsets.statusBars)
                            .background(if (appImage != null) Color.Transparent else Kit.colors.bg),
                    )
                }
                if (room) {
                    if (!c) Box(Modifier.fillMaxSize().fishPiChatWallpaper())
                    appearance.roomImage?.let { image ->
                        AsyncImage(model = image, imageLoader = rememberFishPiImageLoader(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                if (appImage != null) {
                    AsyncImage(
                        model = appImage,
                        imageLoader = rememberFishPiImageLoader(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    val of = Kit.colors.bg
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                listOf(
                                    of.copy(alpha = 0.62f),
                                    of.copy(alpha = 0.28f),
                                    of.copy(alpha = 0.68f),
                                ),
                            ),
                        ),
                    )
                }
            }
            content()
        }
    }
}
