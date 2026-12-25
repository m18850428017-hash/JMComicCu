package com.jmcomiccu.data

import com.jmcomiccu.platform.appContext
import io.kazusa.jmcomic.core.security.AesGcmByteCipher
import io.kazusa.jmcomic.core.security.Base64TextCodec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Account name and password used to sign in again when the session expires. */
data class Credentials(val username: String, val password: String)

/** Storage of the sign-in credentials. */
interface CredentialVault {
    fun save(credentials: Credentials)

    /** Saved credentials; null when none are saved or they cannot be read. */
    fun read(): Credentials?

    fun clear()
}

/**
 * [CredentialVault] encrypted with AES-GCM under a random app-private key kept in the
 * preferences domain. The credentials themselves never leave encrypted storage.
 */
class KeystoreCredentialVault(private val store: TextStore) : CredentialVault {
    private val codec = Base64TextCodec()
    private val keyPrefs = appContext.preferences("credential_key")

    @OptIn(ExperimentalEncodingApi::class)
    private fun cipher(): AesGcmByteCipher {
        val stored = keyPrefs.getString(KeyName)
        val key = if (stored != null) {
            runCatching { Base64.decode(stored) }.getOrNull()
        } else null
        if (key != null && (key.size == 16 || key.size == 24 || key.size == 32)) {
            return AesGcmByteCipher(key)
        }
        val fresh = AesGcmByteCipher.randomKey(32)
        keyPrefs.putString(KeyName, Base64.encode(fresh))
        return AesGcmByteCipher(fresh)
    }

    override fun save(credentials: Credentials) {
        val plain = (credentials.username + Separator + credentials.password).encodeToByteArray()
        val sealed = cipher().encrypt(plain)
        store.write(codec.encode(sealed))
    }

    override fun read(): Credentials? {
        val stored = store.read() ?: return null
        return runCatching {
            val plain = cipher().decrypt(codec.decode(stored)).decodeToString()
            val split = plain.indexOf(Separator)
            Credentials(plain.substring(0, split), plain.substring(split + 1))
        }.getOrElse {
            store.write(null)
            null
        }
    }

    override fun clear() = store.write(null)

    private companion object {
        const val KeyName = "vault_key"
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
