package dev.fishpi.mobile.feature.redpacket

data class RedPacketFormValidationResult(
    val isValid: Boolean,
    val money: Int? = null,
    val count: Int? = null,
    val moneyError: String? = null,
    val countError: String? = null,
    val receiversError: String? = null,
    val messageError: String? = null,
) {
    val firstError: String?
        get() = moneyError ?: messageError ?: countError ?: receiversError
}

internal fun RedPacketFormState.recipientIds() = receivers.trim().split(Regex("[\\s,，]+" )).filter(String::isNotEmpty)

object RedPacketFormValidator {
    fun validate(form: RedPacketFormState): RedPacketFormValidationResult {
        val money = form.money.toIntOrNull()
        val min = if (form.type == RedPacketTypeRockPaperScissors) 256 else 32
        val moneyError = if (money == null || money !in min..10240) "积分范围 $min 至 10240" else null
        val messageError = if (form.message.length > 20) "红包留言最多 20 个 UTF-16 单位" else null
        val count = when (form.type) {
            RedPacketTypeSpecify -> form.recipientIds().size
            RedPacketTypeRockPaperScissors -> 1
            else -> form.count.toIntOrNull()
        }
        return RedPacketFormValidationResult(moneyError == null && messageError == null, money, count, moneyError, null, null, messageError)
    }
}
