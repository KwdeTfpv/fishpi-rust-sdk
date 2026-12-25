package dev.fishpi.mobile.feature.home

import dev.fishpi.mobile.core.ui.UiEffect

internal sealed interface HomeEffect : UiEffect {
    data class Activity(val gained: Int, val signed: Boolean) : HomeEffect
    data class Points(val title: String, val message: String) : HomeEffect
    data class ShowError(val message: String) : HomeEffect
}
