package com.jmcomiccu.feature.detail

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Environment
import android.provider.MediaStore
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
import java.io.OutputStream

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

/** Writes the image of [url] to the gallery; the cached file is copied as is when there is one. */
private suspend fun saveCover(context: Context, url: String, name: String): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val loader = SingletonImageLoader.get(context)
        val result = loader.execute(coverRequest(context, url).newBuilder().allowHardware(false).build())
        check(result is SuccessResult)
        val snapshot = loader.diskCache?.openSnapshot(url)
        if (snapshot != null) {
            snapshot.use {
                val file = it.data.toFile()
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                insertImage(context, name, bounds.outMimeType ?: "image/jpeg") { output ->
                    file.inputStream().use { input -> input.copyTo(output) }
                }
            }
        } else {
            insertImage(context, name, "image/png") { output ->
                check(result.image.toBitmap().compress(Bitmap.CompressFormat.PNG, 100, output))
            }
        }
    }.isSuccess
}

private fun insertImage(context: Context, name: String, mimeType: String, write: (OutputStream) -> Unit) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "$name.${mimeType.substringAfter('/').replace("jpeg", "jpg")}")
        put(MediaStore.Images.Media.MIME_TYPE, mimeType)
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/JMComicCu")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
    try {
        checkNotNull(resolver.openOutputStream(uri)).use(write)
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    } catch (error: Exception) {
        resolver.delete(uri, null, null)
        throw error
    }
}

private const val DoubleTapScale = 2.5f
private const val MaxScale = 5f
