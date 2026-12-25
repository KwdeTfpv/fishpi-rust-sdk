package dev.fishpi.mobile.feature.home

import dev.fishpi.mobile.core.ui.UiEffect

internal sealed interface HomeEffect : UiEffect {
    data class ShowMessage(val message: String) : HomeEffect
    data class ShowError(val message: String) : HomeEffect
}
