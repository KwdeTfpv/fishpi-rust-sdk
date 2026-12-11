package dev.fishpi.mobile.feature.chat.appearance

import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.domain.appearance.AppearanceQuote

enum class AppearanceShopPhase { Loading, Ready, Failed }

sealed interface AppearancePurchaseUiState {
    val quote: AppearanceQuote
    data class Submitting(override val quote: AppearanceQuote) : AppearancePurchaseUiState
    data class Confirmed(override val quote: AppearanceQuote, val receipt: AppearancePurchaseResult) : AppearancePurchaseUiState
    data class Declined(override val quote: AppearanceQuote, val reason: String) : AppearancePurchaseUiState
    data class Review(override val quote: AppearanceQuote, val key: String, val previousExpiry: Long?, val reason: String, val checking: Boolean = false, val inventory: AppearanceInventory? = null) : AppearancePurchaseUiState
}

data class AppearanceShopUiState(
    val phase: AppearanceShopPhase = AppearanceShopPhase.Loading,
    val items: List<AppearanceShopItem> = emptyList(),
    val bubbles: List<PublishedBubble> = emptyList(),
    val bubblesError: String? = null,
    val inventory: AppearanceInventory? = null,
    val inventoryError: String? = null,
    val membership: MembershipStatus? = null,
    val membershipError: String? = null,
    val error: String? = null,
    val journalError: String? = null,
    val purchase: AppearancePurchaseUiState? = null,
) {
    val isLoading: Boolean get() = phase == AppearanceShopPhase.Loading
    val balance: Long? get() = inventory?.balance
}
