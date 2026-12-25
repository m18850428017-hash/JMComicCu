package com.jmcomiccu.feature.reader

/** Pages shown together on one screen; in spreads the first page stays alone and the rest are paired. */
internal fun buildSpreads(pageCount: Int, spread: Boolean): List<List<Int>> {
    if (pageCount <= 0) return emptyList()
    if (!spread) return List(pageCount) { listOf(it) }
    return listOf(listOf(0)) + (1 until pageCount).chunked(2)
}

/** Index of the spread that holds [page]. */
internal fun spreadIndexOf(spreads: List<List<Int>>, page: Int): Int =
    spreads.indexOfFirst { page in it }.takeIf { it >= 0 } ?: if (spreads.isEmpty()) 0 else spreads.lastIndex

/** Pages loaded ahead of [current]. */
internal fun preloadRange(current: Int, pageCount: Int, count: Int): IntRange =
    if (count <= 0 || pageCount <= 0) IntRange.EMPTY else (current + 1)..minOf(current + count, pageCount - 1)

/** Action of a tap in the paged modes. */
internal enum class TapAction { Previous, Next, Toggle }

/** Tap action at [x] of a [width] wide screen; the outer thirds turn pages in reading direction. */
internal fun tapAction(x: Float, width: Float, rightToLeft: Boolean): TapAction {
    if (width <= 0f) return TapAction.Toggle
    val fraction = x / width
    val left = if (rightToLeft) TapAction.Next else TapAction.Previous
    val right = if (rightToLeft) TapAction.Previous else TapAction.Next
    return when {
        fraction < EdgeFraction -> left
        fraction > 1f - EdgeFraction -> right
        else -> TapAction.Toggle
    }
}

/** Tap action at [y] of a [height] tall strip; the top third scrolls back and the bottom third scrolls on. */
internal fun stripTapAction(y: Float, height: Float): TapAction {
    if (height <= 0f) return TapAction.Toggle
    val fraction = y / height
    return when {
        fraction < EdgeFraction -> TapAction.Previous
        fraction > 1f - EdgeFraction -> TapAction.Next
        else -> TapAction.Toggle
    }
}

/** Screen share of each tap edge. */
private const val EdgeFraction = 0.3f

/** Auto scroll distance per second in dp for a speed from 1 to 10. */
internal fun autoScrollDpPerSecond(speed: Int): Float = speed.coerceIn(1, 10) * 24f

/** Decode width for the reader images; zoomed pages use twice the viewport width. */
internal fun decodeWidth(viewportPx: Int, zoomed: Boolean): Int =
    if (zoomed) (viewportPx * 2).coerceAtMost(MaxDecodeWidth).coerceAtLeast(viewportPx) else viewportPx

private const val MaxDecodeWidth = 4096

/**
 * Average color of the outer pixels of an image, as opaque ARGB.
 *
 * @param pixel Reads the ARGB value at a column and a row.
 * @param samples Pixels read along each edge.
 */
internal fun edgeColor(width: Int, height: Int, samples: Int = 24, pixel: (Int, Int) -> Int): Int {
    if (width <= 0 || height <= 0) return OpaqueBlack
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0
    fun add(x: Int, y: Int) {
        val argb = pixel(x.coerceIn(0, width - 1), y.coerceIn(0, height - 1))
        red += (argb shr 16) and 0xFF
        green += (argb shr 8) and 0xFF
        blue += argb and 0xFF
        count++
    }
    val steps = samples.coerceAtLeast(2)
    for (step in 0 until steps) {
        val x = step * (width - 1) / (steps - 1)
        val y = step * (height - 1) / (steps - 1)
        add(x, 0)
        add(x, height - 1)
        add(0, y)
        add(width - 1, y)
    }
    val r = (red / count).toInt()
    val g = (green / count).toInt()
    val b = (blue / count).toInt()
    return OpaqueBlack or (r shl 16) or (g shl 8) or b
}

/** True when dark text reads better than light text on [argb]. */
internal fun isLightColor(argb: Int): Boolean {
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    return (r * 299 + g * 587 + b * 114) / 1000 >= 150
}

/** Text of the status strip: time, battery level when known, and the page position. */
internal fun statusLine(time: String, battery: Int?, pages: String): String =
    listOfNotNull(time, battery?.let { "$it%" }, pages).joinToString("  ·  ")

private const val OpaqueBlack = 0xFF000000.toInt()
