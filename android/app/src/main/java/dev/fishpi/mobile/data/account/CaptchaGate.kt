package dev.fishpi.mobile.data.account

import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class CaptchaRequest(val id: Long, val captchaId: String)

internal object CaptchaGate {
    private const val DEFAULT_CAPTCHA_ID = "6d886bcaec3f86fcfd6f61bff5af2cb4"
    private const val WAIT_SECONDS = 180L
    private val pattern = Regex("^[A-Za-z0-9_-]{1,128}$")
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var active: Pending? = null
    private var sequence = 0L
    private var cached: String? = null

    @Volatile
    private var foreground = true
    private val _request = MutableStateFlow<CaptchaRequest?>(null)
    val request: StateFlow<CaptchaRequest?> = _request.asStateFlow()

    private class Pending(val request: CaptchaRequest) {
        private val latch = CountDownLatch(1)

        @Volatile
        var proof: String? = null

        @Volatile
        var done = false

        fun complete(value: String?) {
            synchronized(this) {
                if (done) return
                proof = value
                done = true
            }
            latch.countDown()
        }

        fun await(): String? {
            latch.await(WAIT_SECONDS, TimeUnit.SECONDS)
            return if (done) proof else null
        }
    }

    fun install() {
        runCatching { accountData(CaptchaNative.install(this)) }
            .onFailure { Log.w("CaptchaGate", "captcha handler unavailable", it) }
    }

    fun rememberCaptchaId(value: String) {
        if (pattern.matches(value)) synchronized(lock) { cached = value }
    }

    fun setForeground(value: Boolean) {
        foreground = value
        if (value) return
        val pending = synchronized(lock) { active?.also { active = null } }
        pending?.complete(null)
        if (pending != null) {
            main.post { if (_request.value?.id == pending.request.id) _request.value = null }
        }
    }

    fun solve(): String? {
        if (!foreground) return null
        var pending: Pending? = null
        var owner = false
        synchronized(lock) {
            val current = active
            if (current != null && !current.done) {
                pending = current
            } else {
                sequence += 1
                val created = Pending(CaptchaRequest(sequence, captchaId()))
                active = created
                pending = created
                owner = true
            }
        }
        val waiting = pending ?: return null
        if (owner) {
            main.post { if (!waiting.done) _request.value = waiting.request }
            val result = waiting.await()
            synchronized(lock) { if (active === waiting) active = null }
            main.post { if (_request.value?.id == waiting.request.id) _request.value = null }
            return result
        }
        return waiting.await()
    }

    fun resolve(proof: String?) {
        val pending = synchronized(lock) { active } ?: return
        pending.complete(proof)
        main.post { if (_request.value?.id == pending.request.id) _request.value = null }
    }

    private fun captchaId(): String = synchronized(lock) { cached } ?: DEFAULT_CAPTCHA_ID
}
