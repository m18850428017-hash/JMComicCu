package com.jmcomiccu.data.download

import androidx.compose.runtime.Immutable
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.platform.restoreScrambledJpeg
import com.jmcomiccu.platform.AppContext
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.platform.ensureDirectory
import io.kazusa.jmcomic.core.platform.readBytesOrNull
import io.kazusa.jmcomic.core.platform.writeBytesAtomic
import io.kazusa.jmcomic.core.platform.writeText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import okio.Path
import okio.Path.Companion.toPath

/** Destination of an export. */
sealed interface ExportTarget {
    /** A folder in the app's document directory; pages go to sub folders. */
    data class Folder(val path: String) : ExportTarget

    /** A zip archive written to [path]. */
    data class Zip(val path: String) : ExportTarget
}

/** Progress of a running export. */
@Immutable
data class ExportProgress(val albumId: String, val done: Int, val total: Int)

/** Receives the files of an export. */
interface ExportWriter {
    fun write(folder: List<String>, fileName: String, mimeType: String, bytes: ByteArray)

    fun close()
}

/** Writes export files as entries of a store-only zip archive. */
class ZipExportWriter(private val target: Path) : ExportWriter {
    private val out = ByteArrayBuilder()
    private val central = mutableListOf<ByteArray>()
    private var count = 0

    override fun write(folder: List<String>, fileName: String, mimeType: String, bytes: ByteArray) {
        val name = (folder + fileName).joinToString("/")
        val nameBytes = name.encodeToByteArray()
        val crc = crc32(bytes)
        val offset = out.size
        out.u32(0x04034b50)
        out.u16(20)
        out.u16(0x0800)
        out.u16(0)
        out.u16(0)
        out.u16(0x21)
        out.u32(crc)
        out.u32(bytes.size.toLong())
        out.u32(bytes.size.toLong())
        out.u16(nameBytes.size)
        out.u16(0)
        out.bytes(nameBytes)
        out.bytes(bytes)
        val entry = ByteArrayBuilder()
        entry.u32(0x02014b50)
        entry.u16(20)
        entry.u16(20)
        entry.u16(0x0800)
        entry.u16(0)
        entry.u16(0)
        entry.u16(0x21)
        entry.u32(crc)
        entry.u32(bytes.size.toLong())
        entry.u32(bytes.size.toLong())
        entry.u16(nameBytes.size)
        entry.u16(0)
        entry.u16(0)
        entry.u16(0)
        entry.u16(0)
        entry.u32(0)
        entry.u32(offset.toLong())
        entry.bytes(nameBytes)
        central += entry.toByteArray()
        count++
    }

    override fun close() {
        val centralStart = out.size
        central.forEach { out.bytes(it) }
        val centralSize = out.size - centralStart
        out.u32(0x06054b50)
        out.u16(0)
        out.u16(0)
        out.u16(count)
        out.u16(count)
        out.u32(centralSize.toLong())
        out.u32(centralStart.toLong())
        out.u16(0)
        target.writeBytesAtomic(out.toByteArray())
    }
}

/** Writes export files into a directory inside the app's document directory. */
class TreeExportWriter(private val root: Path) : ExportWriter {
    override fun write(folder: List<String>, fileName: String, mimeType: String, bytes: ByteArray) {
        var dir = root
        folder.forEach { dir = dir.child(it) }
        dir.ensureDirectory()
        dir.child(fileName).writeBytesAtomic(bytes)
    }

    override fun close() = Unit
}

/** Image file content with its extension and MIME type. */
data class ExportImage(val bytes: ByteArray, val extension: String, val mimeType: String)

/** Writes [entries] through [writer]; [convert] turns a stored page into the exported image. */
internal suspend fun writeExport(
    entries: List<ExportEntry>,
    writer: ExportWriter,
    convert: (ExportEntry) -> ExportImage,
    onProgress: (Int) -> Unit,
) {
    entries.forEachIndexed { index, entry ->
        val image = convert(entry)
        writer.write(entry.folder, "${entry.name}.${image.extension}", image.mimeType, image.bytes)
        onProgress(index + 1)
        yield()
    }
}

/** Extension and MIME type read from the first bytes of an image; null for an unknown format. */
internal fun sniffImage(bytes: ByteArray): Pair<String, String>? = when {
    bytes.startsWith(0xFF, 0xD8, 0xFF) -> "jpg" to "image/jpeg"
    bytes.startsWith(0x89, 0x50, 0x4E, 0x47) -> "png" to "image/png"
    bytes.startsWith(0x47, 0x49, 0x46, 0x38) -> "gif" to "image/gif"
    bytes.size >= 12 && bytes.startsWith(0x52, 0x49, 0x46, 0x46) &&
        bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() -> "webp" to "image/webp"
    else -> null
}

private fun ByteArray.startsWith(vararg values: Int): Boolean =
    size >= values.size && values.indices.all { this[it] == values[it].toByte() }

/** Copies downloaded albums to a folder or a zip file, with scrambled pages restored. */
class DownloadExporter(
    private val context: AppContext,
    private val downloads: DownloadRepository,
    private val scope: CoroutineScope,
) {
    private val mutableProgress = MutableStateFlow<ExportProgress?>(null)
    private val mutableResults = MutableSharedFlow<Outcome<Int>>(extraBufferCapacity = 4)

    /** Running export; null when idle. */
    val progress: StateFlow<ExportProgress?> = mutableProgress.asStateFlow()

    /** Results of finished exports: the number of written files, or an error message. */
    val results: SharedFlow<Outcome<Int>> = mutableResults.asSharedFlow()

    /** Exports the downloaded chapters of [albumId] to [target] unless an export is running. */
    fun export(albumId: String, target: ExportTarget) {
        if (mutableProgress.value != null) return
        mutableProgress.value = ExportProgress(albumId, 0, 0)
        scope.launch {
            val outcome = withContext(Dispatchers.Default) {
                try {
                    val entries = downloads.exportEntries(albumId)
                    if (entries.isEmpty()) return@withContext Outcome.Err("")
                    mutableProgress.value = ExportProgress(albumId, 0, entries.size)
                    val writer = when (target) {
                        is ExportTarget.Folder -> TreeExportWriter(target.path.toPath())
                        is ExportTarget.Zip -> ZipExportWriter(target.path.toPath())
                    }
                    try {
                        writeExport(entries, writer, ::convert) { done ->
                            mutableProgress.value = ExportProgress(albumId, done, entries.size)
                        }
                    } finally {
                        writer.close()
                    }
                    Outcome.Ok(entries.size)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Outcome.Err(error.message.orEmpty())
                }
            }
            mutableProgress.value = null
            mutableResults.emit(outcome)
        }
    }

    private fun convert(entry: ExportEntry): ExportImage {
        val bytes = entry.file.readBytesOrNull() ?: ByteArray(0)
        if (entry.plan.requiresRestore) {
            restoreScrambledJpeg(bytes, entry.plan.segmentCount)?.let { restored ->
                return ExportImage(restored, "jpg", "image/jpeg")
            }
        }
        val (extension, mime) = sniffImage(bytes)
            ?: ((entry.plan.extension?.trimStart('.')?.lowercase() ?: "jpg") to "application/octet-stream")
        return ExportImage(bytes, extension, mime)
    }
}

private class ByteArrayBuilder {
    private var buffer = ByteArray(1024)
    var size: Int = 0
        private set

    private fun ensure(extra: Int) {
        if (size + extra <= buffer.size) return
        var next = buffer.size * 2
        while (next < size + extra) next *= 2
        buffer = buffer.copyOf(next)
    }

    fun bytes(value: ByteArray) {
        ensure(value.size)
        value.copyInto(buffer, size)
        size += value.size
    }

    fun u16(value: Int) {
        ensure(2)
        buffer[size++] = (value and 0xFF).toByte()
        buffer[size++] = ((value ushr 8) and 0xFF).toByte()
    }

    fun u32(value: Long) {
        ensure(4)
        buffer[size++] = (value and 0xFF).toByte()
        buffer[size++] = ((value ushr 8) and 0xFF).toByte()
        buffer[size++] = ((value ushr 16) and 0xFF).toByte()
        buffer[size++] = ((value ushr 24) and 0xFF).toByte()
    }

    fun toByteArray(): ByteArray = buffer.copyOf(size)
}

private fun crc32(data: ByteArray): Long {
    var crc = 0xFFFFFFFFL
    for (b in data) {
        crc = crc xor (b.toLong() and 0xFF)
        repeat(8) {
            crc = if (crc and 1L != 0L) (crc ushr 1) xor 0xEDB88320L else crc ushr 1
        }
    }
    return crc xor 0xFFFFFFFFL
}
