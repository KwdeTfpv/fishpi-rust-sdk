package dev.fishpi.mobile.domain.appearance

data class AppearanceQuote(val productId: String, val revision: Long, val days: Int, val points: Long) {
    init { require(productId.isNotBlank() && revision > 0 && days in setOf(7, 30) && points > 0) }
}
