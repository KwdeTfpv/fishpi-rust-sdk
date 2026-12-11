package dev.fishpi.mobile.domain.command

import android.content.Context
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONArray

internal class CommandKeyStore(context: Context, private val account: String, storeName: String) {
    private val prefs = context.getSharedPreferences(storeName, Context.MODE_PRIVATE)

    fun key(parts: List<String>): String = synchronized(lock) {
        val fingerprint = fingerprint(parts)
        prefs.getString(fingerprint, null) ?: UUID.randomUUID().toString().also {
            check(prefs.edit().putString(fingerprint, it).commit())
        }
    }

    fun clear(parts: List<String>, key: String) {
        synchronized(lock) {
            val fingerprint = fingerprint(parts)
            if (prefs.getString(fingerprint, null) == key) {
                check(prefs.edit().remove(fingerprint).commit())
            }
        }
    }

    private fun fingerprint(parts: List<String>): String = MessageDigest.getInstance("SHA-256")
        .digest(JSONArray(listOf(account) + parts).toString().toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private companion object {
        val lock = Any()
    }
}
