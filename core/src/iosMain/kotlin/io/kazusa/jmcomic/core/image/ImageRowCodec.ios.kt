package io.kazusa.jmcomic.core.image

import io.kazusa.jmcomic.core.result.JmxError
import io.kazusa.jmcomic.core.result.JmxResult

/**
 * iOS implementation hook for the row codec. The in-app reader restores scrambled pages in the
 * app module with Skia; the core chapter-download row codec is not used by the iOS client.
 */
actual fun defaultImageRowCodec(): ImageRowCodec = object : ImageRowCodec {
    override fun decode(bytes: ByteArray, contentType: String?): JmxResult<DecodedImageRows> =
        JmxResult.Failure(JmxError.Decode("iOS core image row codec is not used by the app"))

    override fun encode(image: DecodedImageRows, sourceContentType: String?): JmxResult<RestoredImageBytes> =
        JmxResult.Failure(JmxError.Decode("iOS core image row codec is not used by the app"))
}
