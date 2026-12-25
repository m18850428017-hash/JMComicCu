package com.jmcomiccu

import androidx.compose.ui.graphics.painter.BitmapPainter
import com.jmcomiccu.platform.decodeImageBitmap
import com.jmcomiccu.platform.loadBundledResource
import com.zeroui.kit.DrawableRegistry

/** Registers the app's bundled drawable resources with the shared painter lookup. */
fun registerPlatformDrawables() {
    DrawableRegistry.registerVector(R.drawable.ic_alert_circle, alertCircleVector)
    DrawableRegistry.registerVector(R.drawable.ic_banner, bannerVector)
    loadBundledResource("glass_preview", "jpg")?.let { bytes ->
        decodeImageBitmap(bytes)?.let { DrawableRegistry.register(R.drawable.glass_preview, BitmapPainter(it)) }
    }
    loadBundledResource("contributor_xocio", "png")?.let { bytes ->
        decodeImageBitmap(bytes)?.let { DrawableRegistry.register(R.drawable.contributor_xocio, BitmapPainter(it)) }
    }
}
