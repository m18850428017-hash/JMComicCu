package androidx.compose.ui.platform

import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import androidx.compose.ui.unit.dp
import com.zeroui.kit.compat.Configuration

/** Common stand-in for Android's LocalConfiguration derived from the current window size. */
val LocalConfiguration = compositionLocalWithComputedDefaultOf {
    val size = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    Configuration(
        screenWidthDp = (size.width / density.density).toInt(),
        screenHeightDp = (size.height / density.density).toInt(),
    )
}
