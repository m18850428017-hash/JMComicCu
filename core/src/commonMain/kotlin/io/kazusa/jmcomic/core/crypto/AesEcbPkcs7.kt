package io.kazusa.jmcomic.core.crypto

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.CryptographyProviderApi
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import io.kazusa.jmcomic.core.result.JmxError
import io.kazusa.jmcomic.core.result.JmxResult
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

object AesEcbPkcs7 {
    @OptIn(CryptographyProviderApi::class, DelicateCryptographyApi::class)
    private fun cipher(key: String) = CryptographyProvider.Default.get(AES.ECB)
        .keyDecoder()
        .decodeFromByteArrayBlocking(AES.Key.Format.RAW, key.toByteArray(Charsets.UTF_8))
        .cipher(padding = true)

    @OptIn(ExperimentalEncodingApi::class)
    fun decryptBase64ToString(base64: String, key: String): JmxResult<String> {
        return runCatching {
            val encryptedBytes = Base64.decode(base64)
            cipher(key).decryptBlocking(encryptedBytes).decodeToString()
        }.fold(
            onSuccess = { JmxResult.Success(it) },
            onFailure = { JmxResult.Failure(JmxError.Decode("响应数据解密失败", cause = it)) }
        )
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun encryptStringToBase64(plain: String, key: String): String {
        val encrypted = cipher(key).encryptBlocking(plain.toByteArray(Charsets.UTF_8))
        return Base64.encode(encrypted)
    }
}
