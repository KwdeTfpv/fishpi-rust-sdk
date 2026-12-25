package dev.fishpi.mobile.data

data class HomeWorkSettings(
    val startTime: String = "09:00",
    val endTime: String = "18:00",
    val weekendMode: String = WEEKEND_DOUBLE,
    val customRestDays: Set<Int> = setOf(7),
) {
    fun restDays(): Set<Int> = when (weekendMode) {
        WEEKEND_SINGLE -> setOf(7)
        WEEKEND_CUSTOM -> customRestDays.ifEmpty { setOf(7) }
        else -> setOf(6, 7)
    }

    companion object {
        const val WEEKEND_DOUBLE = "double"
        const val WEEKEND_SINGLE = "single"
        const val WEEKEND_CUSTOM = "custom"
    }
}
