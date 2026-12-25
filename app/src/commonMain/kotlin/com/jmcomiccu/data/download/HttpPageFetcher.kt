package com.jmcomiccu.data.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import com.jmcomiccu.platform.IOException

/** [PageFetcher] over the image HTTP client. */
class HttpPageFetcher(private val client: () -> OkHttpClient) : PageFetcher {
    override suspend fun fetch(url: String, headers: Map<String, String>): ByteArray = withContext(Dispatchers.Default) {
        val request = Request.Builder().url(url).apply { headers.forEach { (key, value) -> header(key, value) } }.build()
        client().newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.bytes()
        }
    }
}
