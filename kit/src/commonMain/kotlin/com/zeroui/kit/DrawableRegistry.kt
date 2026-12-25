package com.zeroui.kit

import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/** Painters and vectors for drawable ids, registered by the app module at startup. */
object DrawableRegistry {
    private val painters = mutableMapOf<Int, Painter>()
    private val vectors = mutableMapOf<Int, ImageVector>()
    private val fallback: Painter = ColorPainter(Color.Transparent)

    fun register(id: Int, painter: Painter) {
        painters[id] = painter
    }

    fun registerVector(id: Int, vector: ImageVector) {
        vectors[id] = vector
    }

    fun painter(id: Int): Painter? = painters[id]

    fun vector(id: Int): ImageVector? = vectors[id]

    fun missing(): Painter = fallback
}
