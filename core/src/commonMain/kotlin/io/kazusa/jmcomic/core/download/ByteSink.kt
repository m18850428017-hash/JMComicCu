package io.kazusa.jmcomic.core.download

import io.kazusa.jmcomic.core.platform.ensureParentDirectory
import io.kazusa.jmcomic.core.platform.platformFileSystem
import okio.BufferedSink
import okio.Path
import okio.buffer

interface ByteSink {
    fun write(bytes: ByteArray)

    /** The slice is borrowed only for this call; implementations must not retain the buffer. */
    fun write(bytes: ByteArray, offset: Int, byteCount: Int) {
        write(bytes.copyOfRange(offset, offset + byteCount))
    }
}

class MemoryByteSink : ByteSink, TruncatingSink {
    private val chunks = mutableListOf<ByteArray>()

    override fun write(bytes: ByteArray) {
        chunks += bytes.copyOf()
    }

    override fun truncate() {
        chunks.clear()
    }

    fun bytes(): ByteArray {
        val size = chunks.sumOf { it.size }
        val out = ByteArray(size)
        var offset = 0
        for (chunk in chunks) {
            chunk.copyInto(out, offset)
            offset += chunk.size
        }
        return out
    }
}

class FileByteSink(
    private val path: Path,
    append: Boolean = false
) : ByteSink, TruncatingSink, AutoCloseable {
    private var stream: BufferedSink = open(append)

    private fun open(append: Boolean): BufferedSink {
        path.ensureParentDirectory()
        return (if (append) platformFileSystem.appendingSink(path) else platformFileSystem.sink(path)).buffer()
    }

    override fun write(bytes: ByteArray) = write(bytes, 0, bytes.size)

    override fun write(bytes: ByteArray, offset: Int, byteCount: Int) {
        stream.write(bytes, offset, byteCount)
    }

    override fun truncate() {
        stream.close()
        stream = open(append = false)
    }

    override fun close() {
        stream.close()
    }
}
