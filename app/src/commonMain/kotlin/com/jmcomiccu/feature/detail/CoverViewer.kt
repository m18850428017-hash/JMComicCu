package com.jmcomiccu.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.jmcomiccu.R
import com.jmcomiccu.comic.coverRequest
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SaveState { Idle, Saving, Saved, Failed }

/** Full screen view of the cover of [albumId] with pinch zoom and saving to the gallery; a tap closes it. */
@Composable
internal fun CoverViewer(albumId: String, coverUrl: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember(coverUrl) { mutableStateOf(fullCoverUrl(coverUrl)) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var save by remember { mutableStateOf(SaveState.Idle) }
    val request = remember(url) { coverRequest(context, url, placeholderUrl = coverUrl) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            scale = if (scale > 1f) 1f else DoubleTapScale
                            offset = Offset.Zero
                        },
                        onTap = { onDismiss() },
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, MaxScale)
                        val limitX = size.width * (scale - 1f) / 2f
                        val limitY = size.height * (scale - 1f) / 2f
                        offset = Offset(
                            (offset.x + pan.x).coerceIn(-limitX, limitX),
                            (offset.y + pan.y).coerceIn(-limitY, limitY),
                        )
                    }
                },
        ) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onError = { url = coverUrl },
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            )
            TextButton(
                text = stringResource(
                    when (save) {
                        SaveState.Saved -> R.string.cover_saved
                        SaveState.Failed -> R.string.cover_save_failed
                        else -> R.string.cover_save
                    },
                ),
                onClick = {
                    save = SaveState.Saving
                    scope.launch {
                        save = if (saveCover(context, url, "JM$albumId")) SaveState.Saved else SaveState.Failed
                    }
                },
                enabled = save == SaveState.Idle || save == SaveState.Failed,
                variant = ButtonVariant.Primary,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp),
            )
        }
    }
}

/** Address of the uncropped cover behind a cropped list cover. */
internal fun fullCoverUrl(url: String): String = url.replace(CropSuffix, "$1")

private val CropSuffix = Regex("""(/media/albums/\d+)_\dx\d(?=\.jpg)""")

/** Writes the image of [url] to the photo library. */
private suspend fun saveCover(context: com.jmcomiccu.platform.AppContext, url: String, name: String): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val loader = SingletonImageLoader.get(com.jmcomiccu.platform.coilPlatformContext)
        val result = loader.execute(coverRequest(context, url).newBuilder().allowHardware(false).build())
        check(result is SuccessResult)
        val bitmap = result.image.toBitmap()
        val bytes = org.jetbrains.skia.Image.makeFromBitmap(bitmap)
            .encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 95)?.bytes
        if (bytes != null) {
            com.jmcomiccu.platform.saveImageToPhotos(bytes)
        } else {
            false
        }
    }.getOrDefault(false)
}

private const val DoubleTapScale = 2.5f
private const val MaxScale = 5f
