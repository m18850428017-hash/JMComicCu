package io.kazusa.jmcomic.core.image

import com.jmcomiccu.platform.platformSync
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.platform.ensureDirectory
import io.kazusa.jmcomic.core.platform.deleteQuietly
import io.kazusa.jmcomic.core.platform.moveReplacingFile
import io.kazusa.jmcomic.core.platform.temporarySibling
import io.kazusa.jmcomic.core.platform.writeBytes
import io.kazusa.jmcomic.core.result.JmxError
import io.kazusa.jmcomic.core.result.JmxResult
import okio.Path

data class FileImageOutputRecord(
    val record: ImageOutputRecord,
    val path: Path
)

class FileImageOutputStore(
    private val directory: Path
) : ImageOutputStore {
    private val lock = Any()
    private val paths = linkedMapOf<ImageOutputKey, Path>()

    override fun put(key: ImageOutputKey, result: ImageRestoreResult): JmxResult<ImageOutputRecord> {
        return when (val stored = putFile(key, result)) {
            is JmxResult.Success -> JmxResult.Success(stored.value.record)
            is JmxResult.Failure -> stored
        }
    }

    fun putFile(key: ImageOutputKey, result: ImageRestoreResult): JmxResult<FileImageOutputRecord> {
        return platformSync(lock) {
            runCatching {
                directory.ensureDirectory()
                val target = directory.child(key.toFileName(result.contentType))
                val temp = target.temporarySibling(".tmp")
                try {
                    temp.writeBytes(result.bytes)
                    moveReplacingFile(temp, target)
                } catch (failure: Throwable) {
                    temp.deleteQuietly()
                    throw failure
                }
                paths[key] = target
                FileImageOutputRecord(
                    record = ImageOutputRecord(
                        key = key,
                        sourceUrl = result.plan.sourceUrl,
                        contentType = result.contentType,
                        byteCount = result.bytes.size,
                        restored = result.restored
                    ),
                    path = target
                )
            }.fold(
                onSuccess = { JmxResult.Success(it) },
                onFailure = {
                    JmxResult.Failure(JmxError.Schema("图片文件写入失败", field = "image.output", cause = it))
                }
            )
        }
    }

    fun path(key: ImageOutputKey): Path? = platformSync(lock) { paths[key] }

    private fun ImageOutputKey.toFileName(contentType: String?): String {
        val extension = extension?.toSafeExtension()
            ?: extensionFromContentType(contentType)
            ?: "img"
        val name = displayFilename.substringBeforeLast('.', displayFilename).ifBlank { filename }
        val safeName = name.replace(Regex("""[^A-Za-z0-9._-]"""), "_").ifBlank { "image" }
        val cachePrefix = cacheKey.take(12).replace(Regex("""[^A-Za-z0-9._-]"""), "_")
        return "${index.toString().padStart(5, '0')}_${safeName}_$cachePrefix.$extension"
    }

    private fun String.toSafeExtension(): String? {
        val safe = lowercase().replace(Regex("""[^a-z0-9]"""), "")
        return safe.takeIf { it.isNotBlank() && it.length <= 8 }
    }

    private fun extensionFromContentType(contentType: String?): String? {
        return when (contentType?.substringBefore(';')?.trim()?.lowercase()) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            else -> null
        }
    }
}
