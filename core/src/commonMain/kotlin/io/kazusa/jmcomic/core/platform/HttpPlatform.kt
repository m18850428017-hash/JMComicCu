package io.kazusa.jmcomic.core.platform

import io.ktor.client.HttpClient

data class HttpEngineConfig(
    val connectTimeoutMillis: Long? = null,
    val readTimeoutMillis: Long? = null,
    val writeTimeoutMillis: Long? = null,
    val callTimeoutMillis: Long? = null,
    val followRedirects: Boolean = true,
    val followSslRedirects: Boolean = true,
    val retryOnConnectionFailure: Boolean = true,
)

expect fun createPlatformHttpClient(config: HttpEngineConfig): HttpClient

expect fun secureRandomBytes(size: Int): ByteArray
