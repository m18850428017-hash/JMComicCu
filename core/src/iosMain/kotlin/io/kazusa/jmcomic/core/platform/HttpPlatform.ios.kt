package io.kazusa.jmcomic.core.platform

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.compression.deflate
import io.ktor.client.plugins.compression.gzip
import io.ktor.client.plugins.websocket.WebSockets

@OptIn(ExperimentalForeignApi::class)
actual fun createPlatformHttpClient(config: HttpEngineConfig): HttpClient = HttpClient(Darwin) {
    followRedirects = config.followRedirects && config.followSslRedirects
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = config.callTimeoutMillis?.takeIf { it > 0 }
            ?: HttpTimeoutConfig.INFINITE_TIMEOUT_MS
        config.connectTimeoutMillis?.takeIf { it > 0 }?.let { connectTimeoutMillis = it }
        config.readTimeoutMillis?.takeIf { it > 0 }?.let { socketTimeoutMillis = it }
    }
    install(ContentEncoding) {
        gzip()
        deflate()
    }
    install(WebSockets)
}

actual fun secureRandomBytes(size: Int): ByteArray = com.jmcomiccu.platform.secureRandomBytesCompat(size)
