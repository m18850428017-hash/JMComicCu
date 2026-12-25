package com.zeroui.kit

import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.Color

/** Painters for drawable ids, registered by the app module at startup. */
object DrawableRegistry {
    private val painters = mutableMapOf<Int, Painter>()
    private val fallback: Painter = ColorPainter(Color.Transparent)

    fun register(id: Int, painter: Painter) {
        painters[id] = painter
    }

    fun painter(id: Int): Painter? = painters[id]

    fun missing(): Painter = fallback
}
