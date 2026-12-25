package com.jmcomiccu.feature.comic

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import coil3.compose.AsyncImage
import com.jmcomiccu.comic.coverRequest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** One cover moving from a list card to the detail page. */
@Stable
class HeroFlight internal constructor(
    val albumId: String,
    val coverUrl: String,
    val title: String,
    internal val source: Rect,
    internal val sourceRadius: Dp,
) {
    /** Landing place relative to the detail page; null until the page lays out its cover. */
    internal var target by mutableStateOf<Rect?>(null)

    /** Page that holds the landing place. */
    internal var page: HeroPageAnchor? = null

    /** Current root position of the landing page, including its slide-in offset; null while it is not attached. */
    internal fun pageOrigin(): Offset? = page?.coordinates?.takeIf { it.isAttached }?.positionInRoot()
}

/** Shared state of the cover transition between a list and the detail page. */
@Stable
class CoverHero {
    /** Flight in progress; null when no cover is moving. */
    var flight by mutableStateOf<HeroFlight?>(null)
        private set

    /** Starts moving the cover of [albumId] from [source], given in root coordinates. */
    fun launch(albumId: String, coverUrl: String, title: String, source: Rect, sourceRadius: Dp) {
        flight = HeroFlight(albumId, coverUrl, title, source, sourceRadius)
    }

    /** True while the cover of [albumId] is drawn by the overlay. */
    fun hides(albumId: String): Boolean = flight?.albumId == albumId

    internal fun target(albumId: String, rect: Rect, page: HeroPageAnchor) {
        flight?.takeIf { it.albumId == albumId }?.let {
            it.page = page
            it.target = rect
        }
    }

    internal fun finish(done: HeroFlight) {
        if (flight === done) flight = null
    }
}

/** Cover transition shared by the whole navigation graph. */
val LocalCoverHero = staticCompositionLocalOf { CoverHero() }

/** Holder of the coordinates of the page that contains hero targets. */
class HeroPageAnchor internal constructor() {
    internal var coordinates: LayoutCoordinates? = null
}

private val LocalHeroPage = compositionLocalOf<HeroPageAnchor?> { null }

/** Page wrapper that measures hero targets relative to the page itself, ignoring its slide-in offset. */
@Composable
fun HeroPage(content: @Composable BoxScope.() -> Unit) {
    val anchor = remember { HeroPageAnchor() }
    Box(Modifier.fillMaxSize().onPlaced { anchor.coordinates = it }) {
        androidx.compose.runtime.CompositionLocalProvider(LocalHeroPage provides anchor) { content() }
    }
}

/** Marks the cover of [albumId] as a landing place; it stays invisible while the overlay draws it. */
fun Modifier.heroTarget(albumId: String): Modifier = composed {
    val hero = LocalCoverHero.current
    val anchor = LocalHeroPage.current
    this
        .onGloballyPositioned { coordinates ->
            val page = anchor?.coordinates
            if (anchor != null && hero.hides(albumId) && page != null && page.isAttached && coordinates.isAttached) {
                hero.target(albumId, page.localBoundingBoxOf(coordinates, clipBounds = false), anchor)
            }
        }
        .graphicsLayer { alpha = if (hero.hides(albumId)) 0f else 1f }
}

/** Marks the cover of [albumId] as a starting place; it stays invisible while the overlay draws it. */
fun Modifier.heroSource(albumId: String): Modifier = composed {
    val hero = LocalCoverHero.current
    graphicsLayer { alpha = if (hero.hides(albumId)) 0f else 1f }
}

/** Same as [heroSource] with [hero] passed in. */
fun Modifier.heroSource(hero: CoverHero, albumId: String): Modifier =
    graphicsLayer { alpha = if (hero.hides(albumId)) 0f else 1f }

/** Last placed coordinates of a hero starting place; bounds are read only when asked. */
class HeroAnchor {
    internal var coordinates: LayoutCoordinates? = null

    /** Root bounds of the anchored layout, or null when it is not attached. */
    fun bounds(): Rect? = coordinates?.takeIf { it.isAttached }?.heroBounds()
}

/** Keeps the coordinates of this layout in [anchor]. */
fun Modifier.heroAnchor(anchor: HeroAnchor): Modifier = onPlaced { anchor.coordinates = it }

/** Root bounds of a layout, for [CoverHero.launch]. */
fun LayoutCoordinates.heroBounds(): Rect {
    val origin = positionInRoot()
    return Rect(origin, androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()))
}

/** Draws the moving cover above all pages. */
@Composable
fun CoverHeroOverlay(hero: CoverHero) {
    val flight = hero.flight ?: return
    val context = LocalContext.current
    val request = remember(flight) { coverRequest(context, flight.coverUrl) }
    val progress = remember(flight) { Animatable(0f) }
    var frame by remember(flight) { mutableLongStateOf(0L) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(flight) {
        val landed = withTimeoutOrNull(TargetWaitMillis) { snapshotFlow { flight.target }.filterNotNull().first() }
        if (landed != null) {
            progress.animateTo(1f, HeroTween)
            withTimeoutOrNull(SettleWaitMillis) {
                var last = flight.pageOrigin()
                while (true) {
                    withFrameNanos { frame = it }
                    val now = flight.pageOrigin()
                    if (last != null && now != null && (now - last).getDistance() < SettledPx) break
                    last = now
                }
            }
        }
        hero.finish(flight)
    }
    Box(Modifier.fillMaxSize().onPlaced { origin = it.positionInRoot() }) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .layout { measurable, _ ->
                    frame
                    val source = flight.source.translate(-origin)
                    val target = flight.target?.translate((flight.pageOrigin() ?: origin) - origin) ?: source
                    val rect = lerp(source, target, progress.value)
                    val width = rect.width.roundToInt().coerceAtLeast(1)
                    val height = rect.height.roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(width, height))
                    layout(width, height) { placeable.place(rect.left.roundToInt(), rect.top.roundToInt()) }
                }
                .graphicsLayer {
                    val radius = lerp(flight.sourceRadius, TargetRadius, progress.value.coerceIn(0f, 1f))
                    shape = RoundedCornerShape(radius)
                    clip = true
                },
        )
    }
}

/** Corner radius of the detail cover. */
private val TargetRadius = 10.dp

/** Fixed-length flight with a fast start and a long, even slowdown that ends exactly on the target. */
private val HeroTween = tween<Float>(durationMillis = 420, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))

private const val TargetWaitMillis = 800L

/** Longest wait after landing for the detail page to stop sliding. */
private const val SettleWaitMillis = 600L

/** Page movement per frame below which the page counts as settled. */
private const val SettledPx = 0.5f
