package dev.fishpi.mobile.domain.session

import dev.fishpi.mobile.data.account.CaptchaGate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal data class CaptchaPrompt(val id: Long, val captchaId: String)

internal object CaptchaVerification {
    val request: Flow<CaptchaPrompt?> =
        CaptchaGate.request.map { pending -> pending?.let { CaptchaPrompt(it.id, it.captchaId) } }

    fun install() = CaptchaGate.install()

    fun resolve(id: Long, proof: String?) = CaptchaGate.resolve(id, proof)

    fun setForeground(value: Boolean) = CaptchaGate.setForeground(value)
}
