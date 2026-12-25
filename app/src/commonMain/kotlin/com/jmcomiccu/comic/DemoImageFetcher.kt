package com.jmcomiccu.comic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri as AndroidUri
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import com.jmcomiccu.data.download.PageFetcher
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream

/** Draws placeholder covers and pages for `demo://cover/<id>` and `demo://page/<chapter>/<index>?w=&h=`. */
class DemoImageFetcher private constructor(private val uri: Uri) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val segments = uri.path.orEmpty().trim('/').split('/')
        val bitmap = when (uri.authority) {
            "cover" -> drawCover(segments.firstOrNull().orEmpty())
            else -> drawPage(
                chapter = segments.getOrNull(0).orEmpty(),
                index = segments.getOrNull(1)?.toIntOrNull() ?: 0,
                width = queryInt("w") ?: 900,
                height = queryInt("h") ?: 1300,
            )
        }
        return ImageFetchResult(image = bitmap.asImage(), isSampled = false, dataSource = DataSource.MEMORY)
    }

    private fun queryInt(name: String): Int? = uri.query.orEmpty().split('&')
        .firstOrNull { it.startsWith("$name=") }
        ?.substringAfter('=')
        ?.toIntOrNull()

    /** Handles the `demo` scheme only. */
    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? =
            if (data.scheme == "demo") DemoImageFetcher(data) else null
    }
}

private fun hueOf(key: String): Float = ((key.hashCode() and 0x7FFFFFFF) % 360).toFloat()

private fun drawCover(id: String): Bitmap {
    val width = 300
    val height = 400
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val hue = hueOf(id)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(
        0f, 0f, width.toFloat(), height.toFloat(),
        Color.HSVToColor(floatArrayOf(hue, 0.45f, 0.95f)),
        Color.HSVToColor(floatArrayOf((hue + 50f) % 360f, 0.65f, 0.6f)),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    paint.shader = null
    paint.color = Color.argb(60, 255, 255, 255)
    canvas.drawCircle(width * 0.75f, height * 0.3f, width * 0.35f, paint)
    paint.color = Color.WHITE
    paint.textSize = 40f
    paint.isFakeBoldText = true
    paint.textAlign = Paint.Align.CENTER
    canvas.drawText("JM$id", width / 2f, height * 0.82f, paint)
    return bitmap
}

private fun drawPage(chapter: String, index: Int, width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.rgb(250, 249, 246))
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val hue = hueOf("$chapter:$index")
    val margin = 36f
    val gap = 24f
    val rows = (height / 650).coerceIn(1, 3)
    val rowHeight = (height - margin * 2 - gap * (rows - 1)) / rows
    for (row in 0 until rows) {
        val top = margin + row * (rowHeight + gap)
        val split = if ((index + row) % 2 == 0) 0.58f else 0.42f
        val cells = listOf(
            RectF(margin, top, margin + (width - margin * 2 - gap) * split, top + rowHeight),
            RectF(margin + (width - margin * 2 - gap) * split + gap, top, width - margin, top + rowHeight),
        )
        cells.forEachIndexed { cell, rect ->
            paint.style = Paint.Style.FILL
            paint.color = Color.HSVToColor(floatArrayOf((hue + cell * 35f + row * 20f) % 360f, 0.18f, 0.97f))
            canvas.drawRect(rect, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 6f
            paint.color = Color.rgb(40, 40, 40)
            canvas.drawRect(rect, paint)
        }
    }
    paint.style = Paint.Style.FILL
    paint.color = Color.rgb(60, 60, 60)
    paint.textAlign = Paint.Align.CENTER
    paint.isFakeBoldText = true
    paint.textSize = 120f
    canvas.drawText("${index + 1}", width / 2f, height / 2f + 40f, paint)
    paint.isFakeBoldText = false
    paint.textSize = 32f
    canvas.drawText("DEMO · $chapter", width / 2f, height - 12f, paint)
    return bitmap
}

/** [PageFetcher] that renders the `demo` scheme images as JPEG. */
class DemoPageFetcher : PageFetcher {
    override suspend fun fetch(url: String, headers: Map<String, String>): ByteArray {
        delay(DemoPageDelayMillis)
        val uri = AndroidUri.parse(url)
        val segments = uri.path.orEmpty().trim('/').split('/')
        val bitmap = when (uri.authority) {
            "cover" -> drawCover(segments.firstOrNull().orEmpty())
            else -> drawPage(
                chapter = segments.getOrNull(0).orEmpty(),
                index = segments.getOrNull(1)?.toIntOrNull() ?: 0,
                width = uri.getQueryParameter("w")?.toIntOrNull() ?: 900,
                height = uri.getQueryParameter("h")?.toIntOrNull() ?: 1300,
            )
        }
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)
        bitmap.recycle()
        return output.toByteArray()
    }
}

private const val DemoPageDelayMillis = 150L
