package com.jmcomiccu.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** Page layout of the reader. */
enum class ReaderMode {
    /** Pages in one vertical strip. */
    Vertical,

    /** One page per screen, turned from left to right. */
    LeftToRight,

    /** One page per screen, turned from right to left. */
    RightToLeft,
}

/** Color behind and between the pages. */
enum class ReaderBackground {
    Black,
    Gray,
    White,

    /** Follows the edge color of the current page. */
    Auto,
}

/** Decode resolution of reader pages as a share of the screen width. */
enum class ImageQuality(val scale: Float) {
    High(1f),
    Medium(0.75f),
    Low(0.5f),
}

/** Reader options. */
@Immutable
@Serializable
data class ReaderPrefs(
    val followSystemBrightness: Boolean = true,
    val brightness: Float = 0.5f,
    val pageGap: Boolean = false,
    val keepScreenOn: Boolean = true,
    val mode: ReaderMode = ReaderMode.Vertical,
    /** Two pages side by side in landscape, for the paged modes. */
    val spreadInLandscape: Boolean = true,
    /** Pages after the current one loaded ahead of time. */
    val preloadPages: Int = 3,
    /** Auto scroll speed of the vertical mode, from 1 to 10. */
    val autoScrollSpeed: Int = 3,
    /** Seconds between automatic page turns of the paged modes. */
    val autoTurnSeconds: Int = 6,
    val background: ReaderBackground = ReaderBackground.Black,
    /** Time, battery and page number while the panels are hidden. */
    val showStatus: Boolean = true,
    /** Vertical strip no wider than a readable width on wide windows. */
    val limitWideWidth: Boolean = true,
    /** Decode resolution of the pages; lower values use less memory and scroll more smoothly. */
    val imageQuality: ImageQuality = ImageQuality.High,
    /** Text size of the novel reader in sp. */
    val novelFontSize: Int = 17,
    /** Line height of the novel reader as a multiple of the text size. */
    val novelLineSpacing: Float = 1.7f,
    /** Color behind novel text; [ReaderBackground.Auto] follows the app theme. */
    val novelBackground: ReaderBackground = ReaderBackground.Auto,
) {
    val paged: Boolean get() = mode != ReaderMode.Vertical
}
