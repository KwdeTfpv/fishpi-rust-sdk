package dev.fishpi.mobile.domain.command

import android.content.Context
import android.util.Base64
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.AccountRepository
import dev.fishpi.mobile.data.account.AccountVault
import dev.fishpi.mobile.data.account.VaultCipher
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal class CommandStorageFailure(message: String, cause: Throwable? = null) : IOException(message, cause)

internal data class CommandOrder(val key: String, val request: List<String>, val price: Long)

internal fun Throwable.rejectedCommand(): Boolean = this is AccountFailure && kind == "api" &&
    (status == 422 || status == 413 || (status == 409 && code in setOf("item_unavailable", "name_taken", "insufficient_points")))

internal class CommandKeyStore(context: Context, private val handle: Long, private val storeName: String) {
    val warning = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    private val app = context.applicationContext
    private val repository = AccountRepository.get(app)
    private fun identity() = repository.accounts.value.current?.takeIf { it.handle == handle }?.user?.userId
    private val account = identity().orEmpty()
    private val prefs by lazy { app.getSharedPreferences(storeName, Context.MODE_PRIVATE) }
    private val cipher by lazy { VaultCipher.open(AccountVault(app).deviceId) }

    private suspend fun <T> access(action: () -> T): T = withContext(Dispatchers.IO) {
        if (account.isBlank() || identity() != account) throw CommandStorageFailure("账号已切换，请重新进入页面。")
        try {
            synchronized(lock) { action() }
        } catch (error: CancellationException) {
            throw error
        } catch (error: CommandStorageFailure) {
            throw error
        } catch (error: Exception) {
            throw CommandStorageFailure("无法读写本地操作记录，本次未发送。请检查存储空间后重试。", error)
        }
    }

    private fun persist(values: Map<String, String?>) {
        val previous = values.keys.associateWith { prefs.getString(it, null) }
        fun write(entries: Map<String, String?>): Boolean {
            val editor = prefs.edit().putString("revision", UUID.randomUUID().toString())
            entries.forEach { (id, value) -> editor.putString(id, value) }
            return editor.commit()
        }
        try {
            if (!write(values)) throw IOException()
        } catch (failure: Exception) {
            runCatching { write(previous) }
            throw failure
        }
    }

    suspend fun key(parts: List<String>): String = access {
        val id = fingerprint(parts)
        val key = prefs.getString(id, null) ?: UUID.randomUUID().toString()
        persist(mapOf(id to key))
        key
    }

    private fun orderId(group: String) = fingerprint(listOf("order", group))

    private fun readOrder(id: String): CommandOrder? {
        val encoded = prefs.getString(id, null) ?: return null
        val bytes = VaultCipher.unseal(cipher, "$storeName/$id", Base64.decode(encoded, Base64.NO_WRAP))
        val json = JSONArray(String(bytes, Charsets.UTF_8))
        return CommandOrder(json.getString(0), (2 until json.length()).map { json.getString(it) }, json.getLong(1))
    }

    suspend fun pending(group: String): CommandOrder? = access { readOrder(orderId(group)) }

    suspend fun begin(request: List<String>, price: Long, expected: CommandOrder?): CommandOrder {
        val owner = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
            ?: throw CommandStorageFailure("当前操作已失效，请重新核对。")
        return access { reserve(request, price, expected, owner) }
    }

    private fun reserve(request: List<String>, price: Long, expected: CommandOrder?, owner: kotlinx.coroutines.Job): CommandOrder {
        val id = orderId(request.first())
        if (id in inFlight) throw CommandStorageFailure("原操作正在提交，请稍后核对。")
        val current = readOrder(id)
        if (current != expected || (current != null && current.request != request)) {
            throw CommandStorageFailure("待核实操作已变化，请刷新后核对原操作。")
        }
        val original = fingerprint(if (request.first() == "membership") request + price.toString() else request)
        val key = current?.key ?: prefs.getString(original, null) ?: UUID.randomUUID().toString()
        val order = current ?: CommandOrder(key, request, price)
        val bytes = JSONArray(listOf(key, order.price) + request).toString().toByteArray(Charsets.UTF_8)
        val sealed = VaultCipher.seal(cipher, "$storeName/$id", bytes)
        persist(mapOf(id to Base64.encodeToString(sealed, Base64.NO_WRAP), original to null))
        inFlight.add(id)
        owner.invokeOnCompletion { inFlight.remove(id) }
        return order
    }

    suspend fun clear(parts: List<String>, key: String): String = cleanup {
        val id = fingerprint(parts)
        if (prefs.getString(id, null) == key) persist(mapOf(id to null))
    }

    suspend fun acknowledge(order: CommandOrder): String = try {
        access {
            val id = orderId(order.request.first())
            if (id in inFlight) throw CommandStorageFailure("原操作正在提交，不能解除记录。")
            if (identity() != account || readOrder(id) != order) throw CommandStorageFailure("账号或操作记录已变化，请重新核对。")
            persist(mapOf(id to null))
        }
        "已解除待核实记录。未发送新请求。"
    } catch (error: CommandStorageFailure) {
        error.message ?: "操作记录未解除，请重新核对。"
    }

    suspend fun finish(order: CommandOrder): String = cleanup {
        val id = orderId(order.request.first())
        if (readOrder(id) == order) persist(mapOf(id to null))
    }

    private suspend fun cleanup(action: () -> Unit): String = withContext(NonCancellable + Dispatchers.IO) {
        try {
            synchronized(lock) { action() }
            ""
        } catch (_: Exception) {
            "本地操作记录清理失败，请核对结果，勿重复提交。".also { warning.value = it }
        }
    }

    private fun fingerprint(parts: List<String>): String = MessageDigest.getInstance("SHA-256")
        .digest(JSONArray(listOf(account) + parts).toString().toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private companion object {
        val lock = Any()
        val inFlight = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    }
}
