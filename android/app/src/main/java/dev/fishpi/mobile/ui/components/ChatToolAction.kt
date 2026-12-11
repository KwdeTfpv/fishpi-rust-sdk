package dev.fishpi.mobile.ui.components

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

internal data class ChatToolAction(
    val id: String,
    val label: String,
    val icon: ImageVector = KitIcons.Extension,
    val enabled: Boolean = true,
    val source: String = "builtin",
    val iconTint: Color? = null,
    val iconBackground: Color? = null,
    val onClick: () -> Unit,
)
