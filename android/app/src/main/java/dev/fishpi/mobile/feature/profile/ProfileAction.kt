package dev.fishpi.mobile.feature.profile

internal sealed interface ProfileAction {
    data object Refresh : ProfileAction
    data object ReadFollow : ProfileAction
    data object ToggleFollow : ProfileAction
    data object MorePosts : ProfileAction
    data object MoreMoons : ProfileAction
    data object MoreMedals : ProfileAction
    data object OpenTransfer : ProfileAction
    data object DismissTransfer : ProfileAction
}
