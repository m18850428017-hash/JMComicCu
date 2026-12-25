package io.kazusa.jmcomic.core.platform

import com.jmcomiccu.platform.secureRandomString
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer

val platformFileSystem: FileSystem get() = FileSystem.SYSTEM

fun Path.existsFile(): Boolean = platformFileSystem.exists(this)

fun Path.isRegularFileFile(): Boolean = platformFileSystem.metadataOrNull(this)?.isRegularFile == true

fun Path.isDirectoryFile(): Boolean = platformFileSystem.metadataOrNull(this)?.isDirectory == true

fun Path.ensureDirectory() {
    platformFileSystem.createDirectories(this)
}

fun Path.ensureParentDirectory() {
    parent?.let { platformFileSystem.createDirectories(it) }
}

fun Path.deleteQuietly() {
    runCatching { platformFileSystem.delete(this, mustExist = false) }
}

fun Path.readTextOrNull(): String? = runCatching {
    if (!existsFile()) null else platformFileSystem.read(this) { readUtf8() }
}.getOrNull()

fun Path.readBytesOrNull(): ByteArray? = runCatching {
    if (!existsFile()) null else platformFileSystem.read(this) { readByteArray() }
}.getOrNull()

fun Path.writeBytes(bytes: ByteArray) {
    ensureParentDirectory()
    platformFileSystem.write(this) { write(bytes) }
}

fun Path.writeText(text: String) {
    ensureParentDirectory()
    platformFileSystem.write(this) { writeUtf8(text) }
}

fun Path.writeBytesAtomic(bytes: ByteArray) {
    ensureParentDirectory()
    val temp = temporarySibling(".tmp")
    try {
        platformFileSystem.write(temp) { write(bytes) }
        moveReplacingFile(temp, this)
    } catch (t: Throwable) {
        temp.deleteQuietly()
        throw t
    }
}

fun Path.writeTextAtomic(text: String) = writeBytesAtomic(text.encodeToByteArray())

fun Path.temporarySibling(suffix: String): Path {
    val parent = parent ?: ".".toPath()
    return parent / ("." + name + "." + secureRandomString(6) + suffix)
}

fun Path.moveReplacingFile(source: Path, target: Path) {
    target.ensureParentDirectory()
    runCatching { platformFileSystem.atomicMove(source, target) }.getOrElse {
        platformFileSystem.delete(target, mustExist = false)
        platformFileSystem.atomicMove(source, target)
    }
}

fun Path.listChildren(): List<Path> =
    if (!isDirectoryFile()) emptyList() else runCatching { platformFileSystem.list(this) }.getOrDefault(emptyList())

fun Path.fileSizeOrZero(): Long = platformFileSystem.metadataOrNull(this)?.size ?: 0L

fun Path.lastModifiedMillisOrZero(): Long = platformFileSystem.metadataOrNull(this)?.lastModifiedAtMillis ?: 0L

fun Path.child(name: String): Path = this / name

fun String.toPathCompat(): Path = toPath()
