package com.jmcomiccu.core

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeroui.kit.components.ReadableContentWidth

/** Window width at or above which pages use their two-column layout. */
val ExpandedWidth = 840.dp

/** Window width at or above which pages are considered tablet sized. */
val MediumWidth = 600.dp

/** Current window width. */
@Composable
@ReadOnlyComposable
fun windowWidth(): Dp = LocalConfiguration.current.screenWidthDp.dp

/** Side padding that centers list content no wider than [maxWidth] in a page as wide as the window. */
@Composable
@ReadOnlyComposable
fun readableSide(maxWidth: Dp = ReadableContentWidth): Dp = ((windowWidth() - maxWidth) / 2).coerceAtLeast(0.dp)

/** [top] and [bottom] padding with the side padding of [readableSide]. */
@Composable
@ReadOnlyComposable
fun readableListPadding(top: Dp, bottom: Dp, maxWidth: Dp = ReadableContentWidth): PaddingValues {
    val side = readableSide(maxWidth)
    return PaddingValues(start = side, end = side, top = top, bottom = bottom)
}
