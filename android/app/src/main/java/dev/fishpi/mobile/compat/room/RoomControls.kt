package dev.fishpi.mobile.compat.room

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import dev.fishpi.mobile.ui.components.FishPiFullScreenDialog
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitPageColumn
import dev.fishpi.mobile.ui.kit.KitTopBar

@Composable
internal fun RoomPage(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    FishPiFullScreenDialog(onDismissRequest = onDismiss, background = Kit.colors.bg) {
        KitPageColumn {
            KitTopBar(title, onBack = onDismiss)
            content()
        }
    }
}
