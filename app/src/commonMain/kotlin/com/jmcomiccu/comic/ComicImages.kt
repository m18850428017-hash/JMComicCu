package com.jmcomiccu.comic

import coil3.Bitmap
import coil3.ImageLoader
import coil3.PlatformContext
import com.jmcomiccu.platform.coilPlatformContext
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.Options
import coil3.size.Dimension
import coil3.size.Size
import coil3.size.pxOrElse
import com.jmcomiccu.data.ImageQuality
import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.IOException
import com.jmcomiccu.platform.decodeScrambledCoilBitmap
import io.kazusa.jmcomic.core.image.ImagePlan
import io.kazusa.jmcomic.core.protocol.JmxProtocolConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.use

/** Request headers of album covers. */
val CoverHeaderMap: Map<String, String> = mapOf(
    "User-Agent" to JmxProtocolConstants.MobileUserAgent,
    "Accept" to "image/avif,image/webp,image/apng,image/*,*/*;q=0.8",
    "Referer" to "https://18comic.vip/",
)

private val CoverHeaders: NetworkHeaders = CoverHeaderMap.toNetworkHeaders()

/** Image request of an album cover; [placeholderUrl] names a cached cover shown while it loads. */
fun coverRequest(context: AppContext, url: String, placeholderUrl: String? = null): ImageRequest =
    ImageRequest.Builder(coilPlatformContext)
        .data(url)
        .httpHeaders(CoverHeaders)
        .memoryCacheKey("cover:$url")
        .placeholderMemoryCacheKey("cover:${placeholderUrl ?: url}")
        .diskCacheKey(url)
        .crossfade(true)
        .build()

/**
 * Image request of a reader page.
 *
 * Scrambled pages are restored by [ScrambledDecoderFactory].
 */
fun readerPageRequest(
    context: AppContext,
    page: ReaderPage,
    viewportWidthPx: Int,
    retryKey: Int,
    placeholderWidthPx: Int? = null,
    quality: ImageQuality = ImageQuality.High,
): ImageRequest {
    val width = scaledWidth(viewportWidthPx, quality)
    val placeholder = placeholderWidthPx?.let { scaledWidth(it, quality) }
    val builder = ImageRequest.Builder(coilPlatformContext)
        .data(page.url)
        .httpHeaders(page.headers.toNetworkHeaders())
        .crossfade(false)
        .memoryCacheKey(readerMemoryKey(page, width, retryKey))
        .placeholderMemoryCacheKey(placeholder?.let { readerMemoryKey(page, it, retryKey) })
        .diskCacheKey(page.plan.cacheKey)
        .size(Size(width, Dimension.Undefined))
    if (page.plan.requiresRestore) builder.decoderFactory(ScrambledDecoderFactory(page.plan))
    return builder.build()
}

private fun scaledWidth(widthPx: Int, quality: ImageQuality): Int =
    if (quality == ImageQuality.High) widthPx else (widthPx * quality.scale).toInt().coerceAtLeast(1)

private fun Map<String, String>.toNetworkHeaders(): NetworkHeaders =
    NetworkHeaders.Builder().apply { forEach { (key, value) -> set(key, value) } }.build()

/** Decodes the image and restores its row segments with Skia on iOS. */
private class ScrambledDecoder(
    private val source: ImageSource,
    private val options: Options,
    private val plan: ImagePlan,
) : Decoder {
    override suspend fun decode(): DecodeResult = withContext(Dispatchers.Default) {
        val bytes = source.source().use { it.readByteArray() }
        val requested = options.size.width.pxOrElse { 0 }
        val bitmap = decodeScrambledCoilBitmap(bytes, plan.segmentCount, requested)
            ?: error("scrambled image decode failed")
        DecodeResult(image = bitmap.asImage(), isSampled = false)
    }
}

private class ScrambledDecoderFactory(private val plan: ImagePlan) : Decoder.Factory {
    override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? =
        if (plan.requiresRestore) ScrambledDecoder(result.source, options, plan) else null

    override fun equals(other: Any?): Boolean = other is ScrambledDecoderFactory && other.plan == plan

    override fun hashCode(): Int = plan.hashCode()
}

/** Fetches http(s) images through the shared core client with image-host routing/failover. */
class NetworkImageFetcher(
    private val clientProvider: () -> OkHttpClient,
    private val url: String,
    private val headers: NetworkHeaders,
) : Fetcher {
    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.Default) {
        val builder = Request.Builder().url(url).get()
        headers.asMap().forEach { (name, values) ->
            values.forEachIndexed { index, value ->
                if (index == 0) builder.header(name, value) else builder.addHeader(name, value)
            }
        }
        val response = clientProvider().newCall(builder.build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
            val bytes = it.body.bytes()
            SourceFetchResult(
                source = ImageSource(
                    source = Buffer().apply { write(bytes) },
                    fileSystem = okio.FileSystem.SYSTEM,
                ),
                mimeType = it.body.contentType()?.toString(),
                dataSource = DataSource.NETWORK,
            )
        }
    }

    class Factory(private val clientProvider: () -> OkHttpClient) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val scheme = data.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return null
            return NetworkImageFetcher(clientProvider, data.toString(), options.httpHeaders)
        }
    }
}

private fun readerMemoryKey(page: ReaderPage, widthPx: Int, retryKey: Int): String =
    "${page.plan.cacheKey}:reader:${page.plan.segmentCount}:$widthPx:$retryKey"
