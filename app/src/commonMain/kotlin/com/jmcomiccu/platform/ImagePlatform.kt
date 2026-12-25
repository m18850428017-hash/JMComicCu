package com.jmcomiccu.platform

import androidx.compose.ui.graphics.ImageBitmap
import coil3.Image
import coil3.PlatformContext

/** Decodes image bytes; [maxSide] > 0 scales the image down to fit that side. */
expect fun decodeImageBitmap(bytes: ByteArray, maxSide: Int = 0): ImageBitmap?

/** Encodes an [ImageBitmap] to PNG or JPEG bytes. */
expect fun encodeImageBitmap(image: ImageBitmap, png: Boolean, quality: Int = 92): ByteArray?

/** Gaussian-ish blur of [image] for the home background blur levels (1..3). */
expect fun blurImageBitmap(image: ImageBitmap, level: Int): ImageBitmap?

/** Decodes and restores a scrambled reader page as a Coil (Skia) bitmap. */
expect fun decodeScrambledCoilBitmap(bytes: ByteArray, segmentCount: Int, targetWidth: Int): coil3.Bitmap?

/** Decodes and restores a scrambled page and encodes it as JPEG for export. */
expect fun restoreScrambledJpeg(bytes: ByteArray, segmentCount: Int, quality: Int = 95): ByteArray?

/** Coil platform context (Android Context; singleton on iOS). */
expect val coilPlatformContext: PlatformContext

/** Dominant edge color of an image as ARGB, or null when sampling fails. */
expect fun coilImageEdgeColor(image: Image): Int?
