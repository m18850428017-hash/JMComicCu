package com.jmcomiccu.data.download

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.Immutable
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.restoreScrambled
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
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Destination of an export. */
sealed interface ExportTarget {
    /** A folder picked with the document tree picker; pages go to sub folders. */
    data class Folder(val tree: Uri) : ExportTarget

    /** A zip file created with the document picker. */
    data class Zip(val file: Uri) : ExportTarget
}

/** Progress of a running export. */
@Immutable
data class ExportProgress(val albumId: String, val done: Int, val total: Int)

/** Receives the files of an export. */
interface ExportWriter {
    fun write(folder: List<String>, fileName: String, mimeType: String, bytes: ByteArray)

    fun close()
}

/** Writes export files as entries of a zip stream. */
class ZipExportWriter(output: OutputStream) : ExportWriter {
    private val zip = ZipOutputStream(output.buffered())

    override fun write(folder: List<String>, fileName: String, mimeType: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry((folder + fileName).joinToString("/")))
        zip.write(bytes)
        zip.closeEntry()
    }

    override fun close() = zip.close()
}

/** Writes export files into a document tree, creating the folders on the way. */
class TreeExportWriter(private val resolver: ContentResolver, tree: Uri) : ExportWriter {
    private val rootDocument = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    private val folders = mutableMapOf<List<String>, Uri>()

    override fun write(folder: List<String>, fileName: String, mimeType: String, bytes: ByteArray) {
        val parent = folderUri(folder)
        val document = DocumentsContract.createDocument(resolver, parent, mimeType, fileName)
            ?: error("createDocument")
        resolver.openOutputStream(document, "w")!!.use { it.write(bytes) }
    }

    override fun close() = Unit

    private fun folderUri(path: List<String>): Uri {
        if (path.isEmpty()) return rootDocument
        folders[path]?.let { return it }
        val parent = folderUri(path.dropLast(1))
        val created = DocumentsContract.createDocument(resolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, path.last())
            ?: error("createDocument")
        folders[path] = created
        return created
    }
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
    private val context: Context,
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
            val outcome = withContext(Dispatchers.IO) {
                try {
                    val entries = downloads.exportEntries(albumId)
                    if (entries.isEmpty()) return@withContext Outcome.Err("")
                    mutableProgress.value = ExportProgress(albumId, 0, entries.size)
                    val writer = when (target) {
                        is ExportTarget.Folder -> TreeExportWriter(context.contentResolver, target.tree)
                        is ExportTarget.Zip -> ZipExportWriter(context.contentResolver.openOutputStream(target.file, "wt")!!)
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
        val bytes = entry.file.readBytes()
        if (entry.plan.requiresRestore) {
            val bitmap = restoreScrambled(bytes, entry.plan.segmentCount)
            val output = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, JpegQuality, output)
            bitmap.recycle()
            return ExportImage(output.toByteArray(), "jpg", "image/jpeg")
        }
        val (extension, mime) = sniffImage(bytes)
            ?: ((entry.plan.extension?.trimStart('.')?.lowercase() ?: "jpg") to "application/octet-stream")
        return ExportImage(bytes, extension, mime)
    }

    private companion object {
        const val JpegQuality = 95
    }
}
