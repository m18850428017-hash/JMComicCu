package com.jmcomiccu.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.kazusa.jmcomic.core.image.ImagePipeline
import coil3.PlatformContext
import coil3.toBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect

private fun makeBitmap(width: Int, height: Int): Bitmap {
    val bitmap = Bitmap()
    bitmap.allocPixels(ImageInfo.makeN32Premul(width, height))
    return bitmap
}

actual fun decodeImageBitmap(bytes: ByteArray, maxSide: Int): ImageBitmap? = runCatching {
    val image = Image.makeFromEncoded(bytes)
    val width = image.width
    val height = image.height
    if (width <= 0 || height <= 0) return@runCatching null
    if (maxSide <= 0 || maxOf(width, height) <= maxSide) {
        return@runCatching image.toComposeImageBitmap()
    }
    val scale = maxSide.toFloat() / maxOf(width, height)
    val targetWidth = (width * scale).toInt().coerceAtLeast(1)
    val targetHeight = (height * scale).toInt().coerceAtLeast(1)
    val bitmap = makeBitmap(targetWidth, targetHeight)
    Canvas(bitmap).drawImageRect(
        image,
        Rect.makeWH(width.toFloat(), height.toFloat()),
        Rect.makeWH(targetWidth.toFloat(), targetHeight.toFloat()),
    )
    bitmap.asComposeImageBitmap()
}.getOrNull()

actual fun encodeImageBitmap(image: ImageBitmap, png: Boolean, quality: Int): ByteArray? = runCatching {
    val skiaImage = Image.makeFromBitmap(image.asSkiaBitmap())
    val format = if (png) EncodedImageFormat.PNG else EncodedImageFormat.JPEG
    skiaImage.encodeToData(format, quality)?.bytes
}.getOrNull()

actual fun blurImageBitmap(image: ImageBitmap, level: Int): ImageBitmap? = runCatching {
    val source = image.asSkiaBitmap()
    val width = source.width
    val height = source.height
    if (width <= 0 || height <= 0) return@runCatching null
    val sigma = when (level) {
        1 -> width / 40f
        2 -> width / 18f
        else -> width / 10f
    }.coerceAtLeast(1f)
    val target = makeBitmap(width, height)
    val paint = Paint().apply {
        imageFilter = ImageFilter.makeBlur(sigma, sigma, FilterTileMode.CLAMP)
    }
    Canvas(target).drawImage(Image.makeFromBitmap(source), 0f, 0f, paint)
    target.asComposeImageBitmap()
}.getOrNull()

actual fun decodeScrambledCoilBitmap(bytes: ByteArray, segmentCount: Int, targetWidth: Int): coil3.Bitmap? = runCatching {
    val source = Image.makeFromEncoded(bytes)
    val width = source.width
    val height = source.height
    if (width <= 0 || height <= 0) return@runCatching null
    val decoded = makeBitmap(width, height)
    source.readPixels(decoded)
    val restored = restoreRows(decoded, segmentCount)
    if (targetWidth in 1 until width) {
        val scale = targetWidth.toFloat() / width
        val targetHeight = (height * scale).toInt().coerceAtLeast(1)
        val scaled = makeBitmap(targetWidth, targetHeight)
        Canvas(scaled).drawImageRect(
            Image.makeFromBitmap(restored),
            Rect.makeWH(width.toFloat(), height.toFloat()),
            Rect.makeWH(targetWidth.toFloat(), targetHeight.toFloat()),
        )
        scaled
    } else restored
}.getOrNull()

actual fun restoreScrambledJpeg(bytes: ByteArray, segmentCount: Int, quality: Int): ByteArray? = runCatching {
    val source = Image.makeFromEncoded(bytes)
    val width = source.width
    val height = source.height
    val decoded = makeBitmap(width, height)
    source.readPixels(decoded)
    val restored = restoreRows(decoded, segmentCount)
    Image.makeFromBitmap(restored).encodeToData(EncodedImageFormat.JPEG, quality)?.bytes
}.getOrNull()

private fun restoreRows(bitmap: Bitmap, segmentCount: Int): Bitmap {
    val width = bitmap.width
    val height = bitmap.height
    if (height <= 0 || segmentCount <= 1) return bitmap
    val moves = ImagePipeline().restoreMoves(height, segmentCount)
    if (moves.isEmpty()) return bitmap
    val output = makeBitmap(width, height)
    val canvas = Canvas(output)
    val image = Image.makeFromBitmap(bitmap)
    for (move in moves) {
        canvas.drawImageRect(
            image,
            Rect.makeLTRB(0f, move.sourceY.toFloat(), width.toFloat(), (move.sourceY + move.height).toFloat()),
            Rect.makeLTRB(0f, move.targetY.toFloat(), width.toFloat(), (move.targetY + move.height).toFloat()),
        )
    }
    return output
}

actual val coilPlatformContext: PlatformContext get() = PlatformContext.INSTANCE

actual fun coilImageEdgeColor(image: coil3.Image): Int? = runCatching {
    val bitmap = image.toBitmap()
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return@runCatching null
    com.jmcomiccu.feature.reader.edgeColor(width, height) { x, y -> bitmap.getColor(x, y) }
}.getOrNull()
