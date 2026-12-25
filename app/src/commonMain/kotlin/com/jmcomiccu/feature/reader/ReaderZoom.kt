package com.jmcomiccu.feature.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Smallest and largest reader zoom. */
internal const val MinZoom = 1f
internal const val MaxZoom = 4f

/** Zoom applied by a double tap. */
internal const val DoubleTapZoom = 2f

/** Scale and offset of the zoomed reader, in screen pixels around the viewport center. */
internal data class ZoomTransform(val scale: Float = MinZoom, val offset: Offset = Offset.Zero) {
    val zoomed: Boolean get() = scale > MinZoom + 0.01f
}

/** Largest offset that keeps the scaled content covering a viewport of [size]. */
internal fun maxOffset(scale: Float, size: Size): Offset =
    Offset((scale - 1f).coerceAtLeast(0f) * size.width / 2f, (scale - 1f).coerceAtLeast(0f) * size.height / 2f)

/** [transform] with the scale limited to the zoom range and the offset kept inside the content. */
internal fun clampTransform(transform: ZoomTransform, size: Size): ZoomTransform {
    val scale = transform.scale.coerceIn(MinZoom, MaxZoom)
    if (scale <= MinZoom) return ZoomTransform()
    val limit = maxOffset(scale, size)
    return ZoomTransform(
        scale = scale,
        offset = Offset(
            transform.offset.x.coerceIn(-limit.x, limit.x),
            transform.offset.y.coerceIn(-limit.y, limit.y),
        ),
    )
}

/** [current] scaled by [factor] while the content under [focus] stays under it. */
internal fun zoomAround(current: ZoomTransform, factor: Float, focus: Offset, size: Size): ZoomTransform {
    val center = Offset(size.width / 2f, size.height / 2f)
    val scale = (current.scale * factor).coerceIn(MinZoom, MaxZoom)
    val applied = scale / current.scale
    val offset = (focus - center) - (focus - center - current.offset) * applied
    return clampTransform(ZoomTransform(scale, offset), size)
}

/** Zoom state of the reader list; vertical movement beyond the offset scrolls [list]. */
@Stable
internal class ReaderZoomState(private val list: LazyListState, private val scope: CoroutineScope) {
    var transform by mutableStateOf(ZoomTransform())
        private set
    var size by mutableStateOf(Size.Zero)
        internal set
    private val animation = Animatable(0f)

    val zoomed: Boolean get() = transform.zoomed

    fun reset() {
        scope.launch { animateTo(ZoomTransform()) }
    }

    /** Zooms to [DoubleTapZoom] at [focus], or back to the full width when zoomed. */
    fun toggle(focus: Offset) {
        val target = if (zoomed) ZoomTransform() else zoomAround(ZoomTransform(), DoubleTapZoom, focus, size)
        val origin = transform
        scope.launch { animateTo(target, origin) }
    }

    fun pinch(factor: Float, focus: Offset, pan: Offset) {
        val zoomedTransform = zoomAround(transform, factor, focus, size)
        transform = zoomedTransform
        drag(pan)
    }

    /** Moves the content by [delta]; vertical movement scrolls the list first, the rest shifts the offset. */
    fun drag(delta: Offset) {
        val scale = transform.scale
        val scrolled = if (delta.y != 0f) -list.dispatchRawDelta(-delta.y / scale) * scale else 0f
        val rest = Offset(delta.x, delta.y - scrolled)
        transform = clampTransform(transform.copy(offset = transform.offset + rest), size)
    }

    /** Continues a vertical drag at [velocityY] pixels per second. */
    fun fling(velocityY: Float) {
        scope.launch {
            var last = 0f
            AnimationState(0f, velocityY).animateDecay(exponentialDecay()) {
                val step = value - last
                last = value
                drag(Offset(0f, step))
                if (abs(velocity) < 50f) cancelAnimation()
            }
        }
    }

    /** Snaps back into the zoom range after a pinch. */
    fun settle() {
        if (transform.scale < MinZoom + 0.05f) reset()
    }

    private suspend fun animateTo(target: ZoomTransform, origin: ZoomTransform = transform) {
        animation.snapTo(0f)
        animation.animateTo(1f) {
            val fraction = value
            transform = ZoomTransform(
                scale = origin.scale + (target.scale - origin.scale) * fraction,
                offset = origin.offset + (target.offset - origin.offset) * fraction,
            )
        }
    }
}

@Composable
internal fun rememberReaderZoomState(list: LazyListState): ReaderZoomState {
    val scope = rememberCoroutineScope()
    return remember(list) { ReaderZoomState(list, scope) }
}

/** Tap, double-tap, pinch and pan handling of the reader viewport; a tap matched by [immediate] skips the double-tap wait. */
@Composable
internal fun Modifier.readerGestures(
    zoom: ReaderZoomState,
    immediate: (Offset) -> Boolean = { false },
    onTap: (Offset) -> Unit,
): Modifier {
    val currentImmediate by rememberUpdatedState(immediate)
    val currentTap by rememberUpdatedState(onTap)
    val slop = LocalViewConfiguration.current.touchSlop
    return this
        .onSizeChanged { zoom.size = it.toSize() }
        .pointerInput(zoom) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                up.consume()
                if (currentImmediate(down.position)) {
                    currentTap(up.position)
                    return@awaitEachGesture
                }
                val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown() }
                if (second == null) {
                    currentTap(up.position)
                } else {
                    second.consume()
                    val secondUp = waitForUpOrCancellation() ?: return@awaitEachGesture
                    secondUp.consume()
                    zoom.toggle(secondUp.position)
                }
            }
        }
        .pointerInput(zoom) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val tracker = VelocityTracker()
                var panning = false
                var pinched = false
                var travel = Offset.Zero
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.size >= 2) {
                        pinched = true
                        zoom.pinch(event.calculateZoom(), event.calculateCentroid(useCurrent = true), event.calculatePan())
                        event.changes.forEach { it.consume() }
                    } else if (pressed.size == 1 && zoom.zoomed) {
                        val change = pressed.first()
                        val delta = change.positionChange()
                        if (!panning) {
                            travel += delta
                            if (travel.getDistance() > slop || pinched) panning = true
                        }
                        if (panning) {
                            tracker.addPosition(change.uptimeMillis, change.position)
                            zoom.drag(delta)
                            change.consume()
                        }
                    }
                } while (event.changes.any { it.pressed })
                if (pinched) zoom.settle()
                if (panning && zoom.zoomed) zoom.fling(tracker.calculateVelocity().y)
            }
        }
}

/** Draws the list with the current zoom. */
internal fun Modifier.zoomed(zoom: ReaderZoomState): Modifier = graphicsLayer {
    val transform = zoom.transform
    scaleX = transform.scale
    scaleY = transform.scale
    translationX = transform.offset.x
    translationY = transform.offset.y
}
