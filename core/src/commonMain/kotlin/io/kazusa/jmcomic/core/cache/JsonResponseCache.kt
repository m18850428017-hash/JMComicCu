package io.kazusa.jmcomic.core.cache

import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime

import com.jmcomiccu.platform.SyncMap
import com.jmcomiccu.platform.platformSync
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.platform.deleteQuietly
import io.kazusa.jmcomic.core.platform.ensureDirectory
import io.kazusa.jmcomic.core.platform.existsFile
import io.kazusa.jmcomic.core.platform.fileSizeOrZero
import io.kazusa.jmcomic.core.platform.lastModifiedMillisOrZero
import io.kazusa.jmcomic.core.platform.listChildren
import io.kazusa.jmcomic.core.platform.moveReplacingFile
import io.kazusa.jmcomic.core.platform.readTextOrNull
import io.kazusa.jmcomic.core.platform.temporarySibling
import io.kazusa.jmcomic.core.platform.writeText
import okio.ByteString.Companion.encodeUtf8
import okio.Path

/**
 * 解密后 JSON 响应的磁盘缓存。
 */
class JsonResponseCache(
    private val directory: Path,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val nowMillis: () -> Long = { platformCurrentTimeMillis() },
) {
    data class Entry(
        val json: String,
        val storedAtMillis: Long,
        val generation: String,
    ) {
        fun ageMillis(nowMillis: Long): Long = (nowMillis - storedAtMillis).coerceAtLeast(0L)
    }

    private val locks = SyncMap<String, Any>()

    fun read(key: String): Entry? = withKeyLock(key) {
        val file = fileFor(key)
        if (!file.existsFile()) return@withKeyLock null
        runCatching {
            val text = file.readTextOrNull() ?: return@runCatching null
            val separator = text.indexOf('\n')
            if (separator <= 0) return@runCatching null
            val header = text.substring(0, separator).split(HEADER_SEPARATOR)
            val storedAt = header.getOrNull(0)?.toLongOrNull() ?: return@runCatching null
            Entry(
                json = text.substring(separator + 1),
                storedAtMillis = storedAt,
                generation = header.getOrNull(1).orEmpty(),
            )
        }.getOrNull()
    }

    fun write(key: String, json: String, generation: String = "") {
        withKeyLock(key) {
            runCatching {
                directory.ensureDirectory()
                val file = fileFor(key)
                val temp = file.temporarySibling(".tmp")
                try {
                    temp.writeText("${nowMillis()}$HEADER_SEPARATOR$generation\n$json")
                    moveReplacingFile(temp, file)
                } catch (failure: Throwable) {
                    temp.deleteQuietly()
                    throw failure
                }
            }
        }
        pruneIfNeeded()
    }

    fun remove(key: String) {
        withKeyLock(key) { runCatching { fileFor(key).deleteQuietly() } }
    }

    fun clear() {
        runCatching {
            entryFiles().forEach { it.deleteQuietly() }
        }
    }

    fun invalidateOtherGenerations(generation: String) {
        runCatching {
            entryFiles().forEach { file ->
                val storedGeneration = runCatching {
                    file.readTextOrNull()?.lineSequence()?.firstOrNull()
                        ?.split(HEADER_SEPARATOR)
                        ?.getOrNull(1)
                        .orEmpty()
                }.getOrNull() ?: return@forEach
                if (storedGeneration != generation) file.deleteQuietly()
            }
        }
    }

    private fun pruneIfNeeded() {
        runCatching {
            val files = entryFiles()
            var total = files.sumOf { it.fileSizeOrZero() }
            if (total <= maxBytes) return@runCatching
            files
                .sortedBy { it.lastModifiedMillisOrZero() }
                .forEach { file ->
                    if (total <= maxBytes) return@forEach
                    val size = file.fileSizeOrZero()
                    file.deleteQuietly()
                    total -= size
                }
        }
    }

    private fun entryFiles(): List<Path> {
        return directory.listChildren().filter { it.name.endsWith(FILE_SUFFIX) }
    }

    private fun fileFor(key: String): Path = directory.child(key.sha256Hex() + FILE_SUFFIX)

    private inline fun <T> withKeyLock(key: String, block: () -> T): T {
        return platformSync(locks.getOrPut(key) { Any() }, block)
    }

    private companion object {
        const val FILE_SUFFIX = ".json"
        const val HEADER_SEPARATOR = "\t"
        const val DEFAULT_MAX_BYTES = 12L * 1024L * 1024L
    }
}

private fun String.sha256Hex(): String {
    return encodeUtf8().sha256().hex()
}
