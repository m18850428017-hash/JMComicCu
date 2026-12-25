package androidx.compose.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.zeroui.kit.compat.Configuration

/** Common stand-in for Android's LocalConfiguration; provided from the window size in AppContent. */
val LocalConfiguration = staticCompositionLocalOf {
    Configuration(screenWidthDp = 390, screenHeightDp = 844)
}

/** Provides [LocalConfiguration] computed from the current Compose window size. */
@Composable
fun ProvidePlatformConfiguration(content: @Composable () -> Unit) {
    val size = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val width = (size.width / density.density).toInt().coerceAtLeast(1)
    val height = (size.height / density.density).toInt().coerceAtLeast(1)
    CompositionLocalProvider(
        LocalConfiguration provides Configuration(screenWidthDp = width, screenHeightDp = height),
        content = content,
    )
}
