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
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import dev.fishpi.mobile.FishPiTheme
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.components.fishPiChatWallpaper
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.shell.HomeLayout
import dev.fishpi.mobile.ui.shell.LocalHomeLayout
import dev.fishpi.mobile.ui.shell.LocalSelectLayout

@Composable
internal fun SceneHost(appearance: AppearanceHost, room: Boolean, content: @Composable () -> Unit) {
    val bindings = appearance.layouts
    val c = bindings.layout == HomeLayout.C
    CompositionLocalProvider(
        LocalHomeLayout provides bindings.layout,
        LocalSelectLayout provides { bindings.choose(next = it) },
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
                            .background(Kit.colors.bg),
                    )
                }
                if (room) {
                    if (!c) Box(Modifier.fillMaxSize().fishPiChatWallpaper())
                    appearance.roomImage?.let { image ->
                        AsyncImage(model = image, imageLoader = rememberFishPiImageLoader(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            content()
        }
    }
}
