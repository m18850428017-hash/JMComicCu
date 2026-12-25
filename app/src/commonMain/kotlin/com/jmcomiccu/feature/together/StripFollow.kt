package com.jmcomiccu.feature.together

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import com.jmcomiccu.data.together.ReadingPlace
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

private const val GlideMillis = 80f
private const val SettledPixels = 1f
private const val ShareSteps = 10_000f

private val LazyListState.middle: Int
    get() = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2

/** Part of [page] above the middle of the screen, from 0 to 1. */
internal fun LazyListState.shareOf(page: Int): Float {
    val items = layoutInfo.visibleItemsInfo
    val item = items.firstOrNull { it.index == page } ?: return if (items.any { it.index > page }) 1f else 0f
    return shareAbove(middle, item.offset, item.size)
}

/** Part of an item above [middle], rounded to the precision that is sent to others. */
internal fun shareAbove(middle: Int, offset: Int, size: Int): Float =
    if (size <= 0) 0f else (((middle - offset).toFloat() / size).coerceIn(0f, 1f) * ShareSteps).roundToInt() / ShareSteps

/** Part of the remaining distance covered within [nanos]. */
internal fun glideStep(nanos: Long): Float = 1f - exp(-nanos / 1_000_000f / GlideMillis)

/** Pixels from the middle of the screen to [place]; null when its page is not next to the visible ones. */
private fun LazyListState.distanceTo(place: ReadingPlace): Float? {
    val items = layoutInfo.visibleItemsInfo
    val page = place.spot.page
    val item = items.firstOrNull { it.index == page }
    if (item != null) return item.offset + item.size * (place.share ?: 0f) - middle
    val height = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat()
    return when (page) {
        (items.lastOrNull() ?: return null).index + 1 -> height
        items.first().index - 1 -> -height
        else -> null
    }
}

/**
 * Moves the strip smoothly towards [target], which may change on the way. Returns the place it settled on,
 * or null when [target] became null.
 *
 * @param onMove called after every step.
 */
internal suspend fun LazyListState.glide(target: () -> ReadingPlace?, onMove: () -> Unit): ReadingPlace? {
    while (true) {
        val start = target() ?: return null
        if (distanceTo(start) == null) {
            scrollToItem(start.spot.page)
            onMove()
            if (distanceTo(start) == null) return start
        }
        var settled: ReadingPlace? = null
        scroll {
            var last = withFrameNanos { it }
            while (true) {
                val place = target() ?: break
                val distance = distanceTo(place) ?: break
                if (abs(distance) < SettledPixels) {
                    settled = place
                    break
                }
                val now = withFrameNanos { it }
                val moved = scrollBy(distance * glideStep(now - last))
                last = now
                onMove()
                if (moved == 0f) {
                    settled = place
                    break
                }
            }
        }
        settled?.let { return it }
    }
}
