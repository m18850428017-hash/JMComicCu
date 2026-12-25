package com.zeroui.kit.effect

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset

/** Duration of one ripple. */
const val LiquidRippleMillis = 1300

/** Holder of the ripple shader; iOS uses the native glass effect instead of AGSL. */
class LiquidRipple internal constructor() {
    fun effect(
        p: Float,
        center: Offset,
        minRadius: Float,
        maxRadius: Float,
        density: Float,
    ): androidx.compose.ui.graphics.RenderEffect? = null
}

@Composable
fun rememberLiquidRipple(): LiquidRipple? = null
