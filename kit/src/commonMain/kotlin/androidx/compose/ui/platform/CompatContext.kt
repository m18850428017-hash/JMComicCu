package androidx.compose.ui.platform

import androidx.compose.runtime.staticCompositionLocalOf
import com.jmcomiccu.platform.appContext

/** Common stand-in for Android's LocalContext; provides the shared AppContext. */
val LocalContext = staticCompositionLocalOf { appContext }
