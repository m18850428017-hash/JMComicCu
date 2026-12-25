package com.jmcomiccu.feature.reader

import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImagePainter
import coil3.toBitmap
import com.jmcomiccu.data.ReaderBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Date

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
    val context = LocalContext.current
    val level = remember { mutableStateOf<Int?>(null) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                level.value = batteryPercent(intent)
            }
        }
        val sticky = ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        sticky?.let { level.value = batteryPercent(it) }
        onDispose { context.unregisterReceiver(receiver) }
    }
    return level
}

private fun batteryPercent(intent: Intent): Int? {
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    return if (level < 0 || scale <= 0) null else level * 100 / scale
}

/** Current time in the system format, updated every minute. */
@Composable
internal fun rememberClockText(): State<String> {
    val context = LocalContext.current
    return produceState(initialValue = DateFormat.getTimeFormat(context).format(Date())) {
        while (true) {
            value = DateFormat.getTimeFormat(context).format(Date())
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
            runCatching {
                val source = success.result.image.toBitmap()
                val bitmap = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
                edgeColor(bitmap.width, bitmap.height) { x, y -> bitmap.getPixel(x, y) }
            }.getOrNull()
        } ?: return@LaunchedEffect
        report(Color(argb))
    }
}

private const val MinuteMillis = 60_000L
