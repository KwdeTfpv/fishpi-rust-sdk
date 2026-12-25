package dev.fishpi.mobile.feature.redpacket

internal data class RedPacketAmounts(val total: Long, val tax: Long?) {
    val net = tax?.let { (total - it).coerceAtLeast(0) }
}

internal fun RedPacketFormState.estimateAmounts(validation: RedPacketFormValidationResult): RedPacketAmounts {
    val unit = validation.money?.toLong() ?: 0L
    val multiplier = if (perShare) validation.count?.takeIf { it in 1..100 } ?: 0 else 1
    val rate = when (type) {
        RedPacketTypeRockPaperScissors -> 15
        RedPacketTypeSpecify -> 1
        else -> 3
    }
    val tax = when {
        membershipActive == true -> 0L
        !membershipKnown -> null
        else -> (unit * rate + 99) / 100 * multiplier
    }
    return RedPacketAmounts(unit * multiplier, tax)
}
