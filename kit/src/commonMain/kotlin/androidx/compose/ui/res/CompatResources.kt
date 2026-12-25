package androidx.compose.ui.res

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import com.zeroui.kit.DrawableRegistry
import com.zeroui.kit.LanguageState
import com.zeroui.kit.StringRegistry

/** Common string lookup compatible with the Android API used by the original app. */
@Composable
fun stringResource(id: Int): String {
    val language = LanguageState.current
    return StringRegistry.resolve(id, language, emptyArray()) ?: ""
}

/** Common formatted string lookup. */
@Composable
fun stringResource(id: Int, vararg formatArgs: Any?): String {
    val language = LanguageState.current
    return StringRegistry.resolve(id, language, formatArgs) ?: ""
}

/** Common drawable lookup; the app registers painters for its drawable ids. */
@Composable
fun painterResource(id: Int): Painter {
    return DrawableRegistry.painter(id) ?: DrawableRegistry.missing()
}
