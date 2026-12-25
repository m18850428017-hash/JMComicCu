package com.jmcomiccu.data

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.readPixels
import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.SyncMap
import com.jmcomiccu.platform.decodeImageBitmap
import com.jmcomiccu.platform.encodeImageBitmap
import com.jmcomiccu.platform.platformCurrentTimeMillis
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.platform.deleteQuietly
import io.kazusa.jmcomic.core.platform.ensureDirectory
import io.kazusa.jmcomic.core.platform.isRegularFileFile
import io.kazusa.jmcomic.core.platform.lastModifiedMillisOrZero
import io.kazusa.jmcomic.core.platform.listChildren
import io.kazusa.jmcomic.core.platform.readBytesOrNull
import io.kazusa.jmcomic.core.platform.writeBytesAtomic
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import okio.ByteString.Companion.toByteString
import okio.Path

object HomeBackground {
    private const val DIR = "home_bg"
    private const val PREFIX = "bg_"

    const val MAX_HISTORY = 12

    private fun dir(context: AppContext): Path = context.filesDir.child(DIR)

    fun file(context: AppContext, name: String): Path? {
        if (name.isEmpty() || name.contains('/')) return null
        return dir(context).child(name).takeIf { it.isRegularFileFile() }
    }

    private val seedCache = SyncMap<String, Int>()

    fun cachedSeed(context: AppContext, name: String): Int {
        if (name.isEmpty()) return 0
        return seedCache.getOrPut(name) { seedColor(context, name) }
    }

    private fun seedColor(context: AppContext, name: String): Int {
        val bytes = file(context, name)?.readBytesOrNull() ?: return 0
        val image = decodeImageBitmap(bytes, 128) ?: return 0
        val pixels = IntArray(image.width * image.height)
        image.readPixels(pixels)
        val counts = QuantizerCelebi.quantize(pixels, 128)
        val seed = Score.score(counts, desired = 1, fallbackColorArgb = null).firstOrNull()
            ?: Score.score(counts, desired = 1, fallbackColorArgb = null, filter = false).firstOrNull()
            ?: return 0
        return seed or 0xFF000000.toInt()
    }

    fun history(context: AppContext): List<Path> =
        dir(context).listChildren()
            .filter { it.isRegularFileFile() && it.name.startsWith(PREFIX) }
            .sortedByDescending { it.lastModifiedMillisOrZero() }

    /** Imports picked image bytes and stores a normalized PNG/JPEG in history. */
    fun import(context: AppContext, bytes: ByteArray, keep: String): String? {
        val image = decodeImageBitmap(bytes) ?: return null
        val isPng = bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()
        val encoded = encodeImageBitmap(image, png = isPng, quality = 92) ?: return null
        val tag = PREFIX + platformCurrentTimeMillis()
        val name = tag + if (isPng) ".png" else ".jpg"
        val target = dir(context).apply { ensureDirectory() }.child(name)
        runCatching { target.writeBytesAtomic(encoded) }.getOrElse { return null }
        trim(context, keep = setOf(keep, name))
        return name
    }

    fun importWallpaper(context: AppContext, raw: Path, keep: String): String? {
        val bytes = raw.readBytesOrNull() ?: return null
        val digest = bytes.toByteString().sha256().hex().take(16)
        val tag = "${PREFIX}wp_$digest"
        history(context).firstOrNull { it.name.substringBeforeLast('.') == tag }?.let {
            touch(context, it.name)
            return it.name
        }
        val image = decodeImageBitmap(bytes)
        val isPng = bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()
        val encoded = if (image != null) encodeImageBitmap(image, png = isPng, quality = 92) else bytes
        if (encoded == null) return null
        val name = tag + if (isPng) ".png" else ".jpg"
        val target = dir(context).apply { ensureDirectory() }.child(name)
        runCatching { target.writeBytesAtomic(encoded) }.getOrElse { return null }
        trim(context, keep = setOf(keep, name))
        return name
    }

    fun touch(context: AppContext, name: String) {
        // Ordering is by file modification time in [history]; re-importing an existing
        // wallpaper keeps its slot, so touching is intentionally a no-op here.
    }

    fun delete(context: AppContext, name: String) {
        file(context, name)?.deleteQuietly()
    }

    private fun trim(context: AppContext, keep: Set<String>) {
        history(context).drop(MAX_HISTORY).filterNot { it.name in keep }.forEach { it.deleteQuietly() }
    }
}
