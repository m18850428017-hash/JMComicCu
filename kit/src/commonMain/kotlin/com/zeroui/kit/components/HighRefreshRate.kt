package com.zeroui.kit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import kotlin.math.abs

/** A display mode reduced to the fields used for selection. */
data class RefreshMode(val id: Int, val rate: Float)

/** Refresh rate selection. iOS manages ProMotion automatically; the API is kept for shared UI. */
object HighRefreshRate {
    const val MAX = -1
    const val SYSTEM = 0

    fun pickModeId(modes: List<RefreshMode>, preference: Int): Int {
        if (modes.size < 2 || preference == SYSTEM) return 0
        val target = if (preference == MAX) modes.maxBy { it.rate }
        else modes.minBy { abs(it.rate - preference) }
        return target.id
    }
}

val LocalRefreshRatePreference = compositionLocalOf { HighRefreshRate.MAX }

@Composable
fun HighRefreshRateEffect(preference: Int = LocalRefreshRatePreference.current) {
    // iOS drives display refresh rate itself; the preference only affects unsupported hosts.
}

@Composable
fun rememberSupportedRefreshRates(): List<Int> = emptyList()
