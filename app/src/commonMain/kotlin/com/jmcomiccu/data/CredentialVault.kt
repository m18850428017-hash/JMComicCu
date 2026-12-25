package com.jmcomiccu.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Account name and password used to sign in again when the session expires. */
data class Credentials(val username: String, val password: String)

/** Storage of the sign-in credentials. */
interface CredentialVault {
    fun save(credentials: Credentials)

    /** Saved credentials; null when none are saved or they cannot be read. */
    fun read(): Credentials?

    fun clear()
}

/** [CredentialVault] encrypted with AES-GCM under a key kept in the Android keystore. */
class KeystoreCredentialVault(private val store: TextStore) : CredentialVault {
    override fun save(credentials: Credentials) {
        val cipher = Cipher.getInstance(Transformation)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val plain = (credentials.username + Separator + credentials.password).toByteArray(Charsets.UTF_8)
        val sealed = cipher.doFinal(plain)
        store.write(encode(cipher.iv) + ":" + encode(sealed))
    }

    override fun read(): Credentials? {
        val stored = store.read() ?: return null
        return runCatching {
            val (iv, sealed) = stored.split(":", limit = 2).let { decode(it[0]) to decode(it[1]) }
            val cipher = Cipher.getInstance(Transformation)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TagBits, iv))
            val plain = String(cipher.doFinal(sealed), Charsets.UTF_8)
            val split = plain.indexOf(Separator)
            Credentials(plain.substring(0, split), plain.substring(split + 1))
        }.getOrElse {
            store.write(null)
            null
        }
    }

    override fun clear() = store.write(null)

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(Provider).apply { load(null) }
        (keyStore.getKey(Alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, Provider)
        generator.init(
            KeyGenParameterSpec.Builder(Alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP)

    private companion object {
        const val Provider = "AndroidKeyStore"
        const val Alias = "account_credentials"
        const val Transformation = "AES/GCM/NoPadding"
        const val TagBits = 128
        const val Separator = '\u0000'
    }
}

/** [CredentialVault] held in memory. */
class MemoryCredentialVault(private var value: Credentials? = null) : CredentialVault {
    override fun save(credentials: Credentials) {
        value = credentials
    }

    override fun read(): Credentials? = value

    override fun clear() {
        value = null
    }
}
