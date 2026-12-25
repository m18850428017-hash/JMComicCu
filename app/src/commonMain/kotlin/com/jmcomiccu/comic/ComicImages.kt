package com.jmcomiccu.comic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Dimension
import coil3.size.Size
import coil3.size.pxOrElse
import com.jmcomiccu.data.ImageQuality
import io.kazusa.jmcomic.core.image.ImagePipeline
import io.kazusa.jmcomic.core.image.ImagePlan
import io.kazusa.jmcomic.core.protocol.JmxProtocolConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Request headers of album covers. */
val CoverHeaderMap: Map<String, String> = mapOf(
    "User-Agent" to JmxProtocolConstants.MobileUserAgent,
    "Accept" to "image/avif,image/webp,image/apng,image/*,*/*;q=0.8",
    "Referer" to "https://18comic.vip/",
)

private val CoverHeaders: NetworkHeaders = CoverHeaderMap.toNetworkHeaders()

/** Image request of an album cover; [placeholderUrl] names a cached cover shown while it loads. */
fun coverRequest(context: Context, url: String, placeholderUrl: String? = null): ImageRequest =
    ImageRequest.Builder(context)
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
 * Scrambled pages are decoded at [viewportWidthPx] and restored by [ScrambledDecoder].
 * [placeholderWidthPx] names a decode width whose cached image is shown while this one loads.
 * [quality] scales both widths.
 */
fun readerPageRequest(
    context: Context,
    page: ReaderPage,
    viewportWidthPx: Int,
    retryKey: Int,
    placeholderWidthPx: Int? = null,
    quality: ImageQuality = ImageQuality.High,
): ImageRequest {
    val width = scaledWidth(viewportWidthPx, quality)
    val placeholder = placeholderWidthPx?.let { scaledWidth(it, quality) }
    val builder = ImageRequest.Builder(context)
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

/** Decodes the whole image once and copies each segment back to its original row range. */
private class ScrambledDecoder(
    private val source: ImageSource,
    private val options: Options,
    private val plan: ImagePlan,
) : Decoder {
    override suspend fun decode(): DecodeResult = withContext(Dispatchers.IO) {
        val bytes = source.source().use { it.readByteArray() }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val requested = options.size.width.pxOrElse { 0 }
        val targetWidth = if (bounds.outWidth > 0 && requested in 1 until bounds.outWidth) requested else bounds.outWidth
        val sampleSize = scrambledSampleSize(bounds.outWidth, bounds.outHeight, targetWidth, plan.segmentCount)
        val restored = restoreScrambled(bytes, plan.segmentCount, sampleSize)
        val bitmap = if (options.bitmapConfig == Bitmap.Config.HARDWARE) restored.toHardware() else restored
        DecodeResult(image = bitmap.asImage(), isSampled = sampleSize > 1)
    }
}

/** Decodes [bytes] at [sampleSize] and moves its [segmentCount] row segments back to their original order. */
internal fun restoreScrambled(bytes: ByteArray, segmentCount: Int, sampleSize: Int = 1): Bitmap {
    val decodeOptions = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val input = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions))
    val rects = segmentRects(input.height, segmentCount)
    if (rects.isEmpty()) return input
    val output = createBitmap(input.width, input.height, input.config ?: Bitmap.Config.ARGB_8888).apply {
        density = input.density
        setHasAlpha(input.hasAlpha())
    }
    val canvas = Canvas(output)
    rects.forEach { rect ->
        canvas.drawBitmap(
            input,
            Rect(0, rect.sourceTop, input.width, rect.sourceBottom),
            Rect(0, rect.targetTop, input.width, rect.targetBottom),
            null,
        )
    }
    input.recycle()
    return output
}

/** GPU copy of this bitmap; the software one is recycled. Returns this bitmap when the copy fails. */
private fun Bitmap.toHardware(): Bitmap {
    val copy = copy(Bitmap.Config.HARDWARE, false) ?: return this
    recycle()
    return copy
}

private class ScrambledDecoderFactory(private val plan: ImagePlan) : Decoder.Factory {
    override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? =
        if (plan.requiresRestore) ScrambledDecoder(result.source, options, plan) else null

    override fun equals(other: Any?): Boolean = other is ScrambledDecoderFactory && other.plan == plan

    override fun hashCode(): Int = plan.hashCode()
}

/** Row range of one segment in the source and in the restored image. */
internal data class SegmentRect(
    val sourceTop: Int,
    val sourceBottom: Int,
    val targetTop: Int,
    val targetBottom: Int,
)

/** Segment moves of [ImagePipeline.restoreMoves], ordered by their target position. */
internal fun segmentRects(sourceHeight: Int, segmentCount: Int): List<SegmentRect> {
    if (sourceHeight <= 0 || segmentCount <= 1) return emptyList()
    return ImagePipeline().restoreMoves(sourceHeight, segmentCount)
        .sortedBy { it.targetY }
        .map { move ->
            SegmentRect(
                sourceTop = move.sourceY,
                sourceBottom = move.sourceY + move.height,
                targetTop = move.targetY,
                targetBottom = move.targetY + move.height,
            )
        }
}

/** Largest power of two that keeps the decoded width at or above [targetWidth]. */
internal fun sampleSize(sourceWidth: Int, targetWidth: Int): Int {
    if (sourceWidth <= 0 || targetWidth <= 0) return 1
    var sample = 1
    while (sourceWidth / (sample * 2) >= targetWidth) sample *= 2
    return sample
}

/** [sampleSize] limited to values that divide every segment boundary. */
internal fun scrambledSampleSize(sourceWidth: Int, sourceHeight: Int, targetWidth: Int, segmentCount: Int): Int {
    if (sourceHeight <= 0) return 1
    var sample = sampleSize(sourceWidth, targetWidth)
    if (segmentCount <= 1) return sample
    val baseHeight = sourceHeight / segmentCount
    val remainder = sourceHeight % segmentCount
    while (sample > 1) {
        if (baseHeight % sample == 0 && remainder % sample == 0) return sample
        sample /= 2
    }
    return 1
}

private fun readerMemoryKey(page: ReaderPage, widthPx: Int, retryKey: Int): String =
    "${page.plan.cacheKey}:reader:${page.plan.segmentCount}:$widthPx:$retryKey"
