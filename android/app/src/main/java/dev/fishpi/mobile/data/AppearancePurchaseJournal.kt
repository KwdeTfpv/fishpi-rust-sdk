package dev.fishpi.mobile.data

import android.content.Context
import dev.fishpi.mobile.domain.appearance.AppearanceQuote
import org.json.JSONObject
import java.io.IOException

internal data class PendingAppearancePurchase(val quote: AppearanceQuote, val key: String, val previousExpiry: Long?)

internal class AppearancePurchaseJournal(context: Context, private val userId: String) {
    private val prefs = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
    init { require(userId.isNotBlank()) }
    fun read(): PendingAppearancePurchase? = synchronized(lock) {
        prefs.getString(userId, null)?.let(::JSONObject)?.let {
            PendingAppearancePurchase(it.getJSONObject("quote").toQuote(), it.getString("key"), if (it.isNull("previousExpiry")) null else it.getLong("previousExpiry"))
        }
    }
    fun begin(value: PendingAppearancePurchase): Boolean = synchronized(lock) {
        if (prefs.contains(userId) || userId in running) return false
        val entry = JSONObject().put("quote", value.quote.json()).put("key", value.key).put("previousExpiry", value.previousExpiry ?: JSONObject.NULL)
        if (!prefs.edit().putString(userId, entry.toString()).commit()) throw IOException("无法保存购买核对记录")
        running[userId] = value.key
        true
    }
    fun end(key: String) = synchronized(lock) { if (running[userId] == key) running.remove(userId); Unit }
    fun isRunning(key: String): Boolean = synchronized(lock) { running[userId] == key }
    fun clear(key: String) = synchronized(lock) {
        if (read()?.key == key && !prefs.edit().remove(userId).commit()) throw IOException("无法清除购买核对记录")
    }
    companion object {
        private const val Prefs = "appearance-purchase-reviews"
        private val lock = Any()
        private val running = mutableMapOf<String, String>()
        fun forget(context: Context, userId: String) = synchronized(lock) {
            if (!context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).edit().remove(userId).commit()) throw IOException("无法清除购买核对记录")
        }
    }
}
