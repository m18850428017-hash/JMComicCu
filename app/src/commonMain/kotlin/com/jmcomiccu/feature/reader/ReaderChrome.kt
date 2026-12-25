package com.jmcomiccu.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import coil3.compose.AsyncImagePainter
import com.jmcomiccu.data.ReaderBackground
import com.jmcomiccu.platform.AppEnvironment
import com.jmcomiccu.platform.coilImageEdgeColor
import com.jmcomiccu.platform.platformCurrentTimeMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Text color on the reader background. */
internal val LocalReaderInk = staticCompositionLocalOf { Color.White }

/** Fixed color of [background]; null for [ReaderBackground.Auto]. */
internal fun ReaderBackground.fixedColor(): Color? = when (this) {
    ReaderBackground.Black -> Color.Black
    ReaderBackground.Gray -> Color(0xFF1C1C1E)
    ReaderBackground.White -> Color(0xFFF4F4F2)
    ReaderBackground.Auto -> null
}

/** Ink that reads on [background]. */
internal fun inkOn(background: Color): Color {
    val argb = (0xFF shl 24) or
        ((background.red * 255).toInt() shl 16) or
        ((background.green * 255).toInt() shl 8) or
        (background.blue * 255).toInt()
    return if (isLightColor(argb)) Color(0xFF1A1A1A) else Color.White
}

/** Battery level in percent, updated while composed; null when unknown. */
@Composable
internal fun rememberBatteryLevel(): State<Int?> {
    return produceState<Int?>(AppEnvironment.batteryLevelPercent()) {
        while (true) {
            value = AppEnvironment.batteryLevelPercent()
            delay(BatteryPollMillis)
        }
    }
}

/** Current time in the system format, updated every minute. */
@Composable
internal fun rememberClockText(): State<String> {
    return produceState(initialValue = AppEnvironment.clockText()) {
        while (true) {
            value = AppEnvironment.clockText()
            val now = platformCurrentTimeMillis()
            delay(MinuteMillis - now % MinuteMillis + 50)
        }
    }
}

/** Reports the edge color of a loaded page through [onColor] when [enabled]. */
@Composable
internal fun PageEdgeColorEffect(state: AsyncImagePainter.State, enabled: Boolean, onColor: (Color) -> Unit) {
    val report by rememberUpdatedState(onColor)
    val success = state as? AsyncImagePainter.State.Success
    LaunchedEffect(success, enabled) {
        if (!enabled || success == null) return@LaunchedEffect
        val argb = withContext(Dispatchers.Default) {
            runCatching { coilImageEdgeColor(success.result.image) }.getOrNull()
        } ?: return@LaunchedEffect
        report(Color(argb))
    }
}

private const val MinuteMillis = 60_000L
private const val BatteryPollMillis = 30_000L
