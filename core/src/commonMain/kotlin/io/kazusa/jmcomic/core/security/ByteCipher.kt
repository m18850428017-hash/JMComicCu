package io.kazusa.jmcomic.core.security

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.CryptographyProviderApi
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import io.kazusa.jmcomic.core.platform.secureRandomBytes
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

interface ByteCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(cipherText: ByteArray): ByteArray
}

@OptIn(CryptographyProviderApi::class, DelicateCryptographyApi::class)
class AesGcmByteCipher(
    private val keyBytes: ByteArray
) : ByteCipher {
    private val key = run {
        require(keyBytes.size == 16 || keyBytes.size == 24 || keyBytes.size == 32) {
            "AES key must be 16/24/32 bytes"
        }
        CryptographyProvider.Default.get(AES.GCM)
            .keyDecoder()
            .decodeFromByteArrayBlocking(AES.Key.Format.RAW, keyBytes)
    }

    override fun encrypt(plain: ByteArray): ByteArray {
        val iv = secureRandomBytes(IV_BYTES)
        val encrypted = key.cipher().encryptWithIvBlocking(iv, plain)
        return iv + encrypted
    }

    override fun decrypt(cipherText: ByteArray): ByteArray {
        require(cipherText.size > IV_BYTES) { "cipher text too short" }
        val iv = cipherText.copyOfRange(0, IV_BYTES)
        val payload = cipherText.copyOfRange(IV_BYTES, cipherText.size)
        return key.cipher().decryptWithIvBlocking(iv, payload)
    }

    companion object {
        const val IV_BYTES = 12

        fun randomKey(sizeBytes: Int = 32): ByteArray = secureRandomBytes(sizeBytes)
    }
}

class Base64TextCodec {
    @OptIn(ExperimentalEncodingApi::class)
    fun encode(bytes: ByteArray): String = Base64.encode(bytes)

    @OptIn(ExperimentalEncodingApi::class)
    fun decode(text: String): ByteArray = Base64.decode(text)
}
