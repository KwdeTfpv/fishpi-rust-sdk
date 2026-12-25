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
        val kept = form.message.count { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in '一'..'鿿' || it.isWhitespace() || it in ",，.。！!?？《》" }
        val messageError = when {
            form.message.any { it.isISOControl() } -> "红包留言不能包含控制字符"
            kept > 20 -> "过滤后的红包留言最多 20 个 UTF-16 单位"
            else -> null
        }
        val count = when (form.type) {
            RedPacketTypeSpecify -> form.recipientIds().size
            RedPacketTypeRockPaperScissors -> 1
            else -> form.count.toIntOrNull()
        }
        val minimum = if (form.type == RedPacketTypeHeartbeat) 5 else 1
        val countError = if (form.type != RedPacketTypeSpecify && (count == null || count !in minimum..100)) "个数范围 $minimum 至 100" else null
        val receiversError = if (form.type == RedPacketTypeSpecify) {
            val ids = form.recipientIds()
            if (ids.size !in 1..100 || ids.distinct().size != ids.size || ids.any { id -> id.any { it !in '0'..'9' } }) "请选择 1 至 100 名不同的接收人" else null
        } else null
        return RedPacketFormValidationResult(listOfNotNull(moneyError, messageError, countError, receiversError).isEmpty(), money, count, moneyError, countError, receiversError, messageError)
    }
}
