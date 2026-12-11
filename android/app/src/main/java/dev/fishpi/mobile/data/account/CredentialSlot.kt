package dev.fishpi.mobile.data.account

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.annotation.Keep
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal enum class CredentialKind(val tag: String) {
    Website("website"),
    Delegated("delegated");

    companion object {
        fun fromTag(tag: String): CredentialKind = entries.singleOrNull { it.tag == tag }
            ?: throw IllegalStateException("Unknown credential slot kind")
    }
}

@Keep
internal class CredentialSlot internal constructor(
    val id: String,
    private val vault: AccountVault,
) {
    fun load(): ByteArray? = vault.loadRecord(id)

    fun compareExchange(expected: ByteArray?, replacement: ByteArray?): Boolean =
        vault.exchangeRecord(id, expected, replacement)
}

internal object VaultCipher {
    private const val PROVIDER = "AndroidKeyStore"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private fun store() = KeyStore.getInstance(PROVIDER).apply { load(null) }
    private fun alias(device: String) = "dev.fishpi.mobile.account.v1.$device"

    fun create(device: String): SecretKey {
        val alias = alias(device)
        check(!store().containsAlias(alias)) { "Account key already exists" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generateKey()
        }
    }

    fun open(device: String): SecretKey = store().getKey(alias(device), null) as? SecretKey
        ?: throw GeneralSecurityException("Account key is unavailable")

    fun sealRecord(key: SecretKey, binding: String, value: ByteArray?): ByteArray {
        val frame = if (value == null) byteArrayOf(0) else byteArrayOf(1) + value
        return try {
            seal(key, binding, frame)
        } finally {
            frame.fill(0)
        }
    }

    fun readRecord(key: SecretKey, binding: String, sealed: ByteArray): ByteArray? {
        val frame = unseal(key, binding, sealed)
        return try {
            when {
                frame.size == 1 && frame[0] == 0.toByte() -> null
                frame.isNotEmpty() && frame[0] == 1.toByte() -> frame.copyOfRange(1, frame.size)
                else -> throw GeneralSecurityException("Invalid encrypted slot record")
            }
        } finally {
            frame.fill(0)
        }
    }

    fun seal(key: SecretKey, binding: String, value: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES) { "Unexpected account cipher parameters" }
        cipher.updateAAD(binding.toByteArray(Charsets.UTF_8))
        return cipher.iv + cipher.doFinal(value)
    }

    fun unseal(key: SecretKey, binding: String, sealed: ByteArray): ByteArray {
        if (sealed.size < IV_BYTES + TAG_BITS / 8) throw GeneralSecurityException("Invalid encrypted account data")
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
        cipher.updateAAD(binding.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }
}
