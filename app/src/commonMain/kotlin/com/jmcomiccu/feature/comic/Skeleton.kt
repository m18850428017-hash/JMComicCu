package com.jmcomiccu.feature.comic

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.theme.ZeroTheme

/** Shared sweep position of the skeleton shimmer, from -1 to 2. */
private val LocalShimmer = compositionLocalOf<State<Float>?> { null }

/** Provides one shimmer sweep to every [skeleton] block inside [content]. */
@Composable
fun SkeletonScope(content: @Composable () -> Unit) {
    val reduced = LocalReducedMotion.current
    val sweep = if (reduced) {
        remember { mutableFloatStateOf(0.5f) }
    } else {
        rememberInfiniteTransition(label = "skeleton").animateFloat(
            initialValue = -1f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(tween(ShimmerMillis, easing = LinearEasing), RepeatMode.Restart),
            label = "skeletonSweep",
        )
    }
    CompositionLocalProvider(LocalShimmer provides sweep, content = content)
}

/** Placeholder block with a moving highlight. */
@Composable
fun Modifier.skeleton(shape: Shape = RoundedCornerShape(8.dp)): Modifier {
    val base = ZeroTheme.colors.content.copy(alpha = if (ZeroTheme.isDark) 0.08f else 0.06f)
    val shine = ZeroTheme.colors.content.copy(alpha = if (ZeroTheme.isDark) 0.14f else 0.11f)
    val sweep = LocalShimmer.current
    return this
        .clip(shape)
        .background(base)
        .drawWithCache {
            onDrawBehind {
                val position = sweep?.value ?: return@onDrawBehind
                val span = size.width.coerceAtLeast(1f)
                val center = span * position
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, shine, Color.Transparent),
                        start = Offset(center - span * 0.6f, 0f),
                        end = Offset(center + span * 0.6f, size.height),
                    ),
                )
            }
        }
}

/** Skeleton of a comic tile: cover, two title lines and an author line. */
@Composable
fun ComicTileSkeleton(modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(bottom = 6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).skeleton(RoundedCornerShape(10.dp)))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(0.92f).height(12.dp).skeleton())
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(0.64f).height(12.dp).skeleton())
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(0.4f).height(10.dp).skeleton())
    }
}

/** Grid items standing in for the first page of a comic grid. */
fun LazyGridScope.comicGridSkeleton(count: Int = SkeletonTiles) {
    items(count, key = { "skeleton:$it" }, contentType = { "skeleton" }) {
        SkeletonScope { ComicTileSkeleton() }
    }
    item(key = "skeleton:end", span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(24.dp)) }
}

/** Skeleton of the album page: header card, action card and chapter tiles. */
@Composable
fun DetailSkeleton(contentPadding: PaddingValues) {
    SkeletonScope {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding() + 8.dp),
        ) {
            SkeletonCard {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.weight(0.42f).aspectRatio(3f / 4f).skeleton(RoundedCornerShape(10.dp)))
                    Column(modifier = Modifier.weight(0.58f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.fillMaxWidth().height(18.dp).skeleton())
                        Box(Modifier.fillMaxWidth(0.7f).height(18.dp).skeleton())
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.width(72.dp).height(22.dp).skeleton(RoundedCornerShape(12.dp)))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            repeat(2) { Box(Modifier.width(56.dp).height(22.dp).skeleton(RoundedCornerShape(12.dp))) }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(4) { Box(Modifier.width(52.dp).height(26.dp).skeleton(RoundedCornerShape(12.dp))) }
                }
            }
            SkeletonCard {
                Box(Modifier.fillMaxWidth().height(56.dp).skeleton(RoundedCornerShape(16.dp)))
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(3) { Box(Modifier.weight(1f).height(64.dp).skeleton(RoundedCornerShape(16.dp))) }
                }
            }
            SkeletonCard {
                Box(Modifier.width(64.dp).height(14.dp).skeleton())
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(12.dp).skeleton())
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth(0.8f).height(12.dp).skeleton())
            }
        }
    }
}

/** Placeholder rows for the first page of a list with a cover per row. */
@Composable
fun MediaListSkeleton(count: Int = 6, cover: Boolean = true) {
    SkeletonScope {
        Column(Modifier.fillMaxWidth()) {
            repeat(count) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ZeroTheme.colors.card)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (cover) Box(Modifier.width(72.dp).aspectRatio(3f / 4f).skeleton(RoundedCornerShape(10.dp)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.fillMaxWidth(0.9f).height(14.dp).skeleton())
                        Box(Modifier.fillMaxWidth(0.5f).height(12.dp).skeleton())
                        Box(Modifier.fillMaxWidth(0.35f).height(10.dp).skeleton())
                    }
                }
            }
        }
    }
}

/** Placeholder card for a block of tags. */
@Composable
fun TagCardSkeleton() {
    SkeletonScope {
        SkeletonCard {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) { Box(Modifier.width(60.dp).height(30.dp).skeleton(RoundedCornerShape(12.dp))) }
            }
        }
    }
}

/** Skeleton rows below a header that is already known. */
@Composable
fun DetailBodySkeleton() {
    SkeletonScope {
        Column(Modifier.fillMaxWidth()) {
            SkeletonCard {
                Box(Modifier.fillMaxWidth().height(56.dp).skeleton(RoundedCornerShape(16.dp)))
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(3) { Box(Modifier.weight(1f).height(64.dp).skeleton(RoundedCornerShape(16.dp))) }
                }
            }
            SkeletonCard {
                Box(Modifier.fillMaxWidth().height(12.dp).skeleton())
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth(0.8f).height(12.dp).skeleton())
            }
        }
    }
}

/** Skeleton of the home feed: one screen of four cards. */
@Composable
fun FeedSkeleton(contentPadding: PaddingValues, columns: Int) {
    SkeletonScope {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            repeat(4 / columns) {
                Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(columns) { Box(Modifier.weight(1f).fillMaxSize().skeleton(RoundedCornerShape(18.dp))) }
                }
            }
        }
    }
}

@Composable
private fun SkeletonCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(ZeroTheme.colors.card)
            .padding(16.dp),
        content = content,
    )
}

private const val ShimmerMillis = 1_300
private const val SkeletonTiles = 9
