package io.kazusa.jmcomic.core.security

import com.jmcomiccu.platform.platformSync

import io.kazusa.jmcomic.core.cache.KeyValueStore
import io.kazusa.jmcomic.core.download.ChapterDownloadTaskStore
import io.kazusa.jmcomic.core.download.PersistedChapterDownloadTask
import io.kazusa.jmcomic.core.json.JmxJson

import io.kazusa.jmcomic.core.platform.existsFile
import io.kazusa.jmcomic.core.platform.readBytesOrNull
import io.kazusa.jmcomic.core.platform.writeBytesAtomic
import okio.Path
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class EncryptingKeyValueStore(
    private val delegate: KeyValueStore,
    private val cipher: ByteCipher,
    private val textCodec: Base64TextCodec = Base64TextCodec()
) : KeyValueStore {
    override fun getString(key: String): String? {
        val raw = delegate.getString(key) ?: return null
        return runCatching {
            val plain = cipher.decrypt(textCodec.decode(raw))
            String(plain, Charsets.UTF_8)
        }.getOrNull()
    }

    override fun putString(key: String, value: String?) {
        if (value == null) {
            delegate.putString(key, null)
            return
        }
        val encrypted = cipher.encrypt(value.toByteArray(Charsets.UTF_8))
        delegate.putString(key, textCodec.encode(encrypted))
    }
}

class EncryptingChapterDownloadTaskStore(
    private val file: Path,
    private val cipher: ByteCipher,
    private val json: Json = JmxJson
) : ChapterDownloadTaskStore {
    private val lock = Any()

    override fun loadAll(): List<PersistedChapterDownloadTask> = platformSync(lock) {
        if (!file.existsFile()) return emptyList()
        return runCatching {
            val decrypted = cipher.decrypt(file.readBytesOrNull() ?: return@runCatching emptyList())
            val json = String(decrypted, Charsets.UTF_8)
            if (json.isBlank()) emptyList()
            else this.json.decodeFromString<List<PersistedChapterDownloadTask>>(json)
        }.getOrDefault(emptyList())
    }

    override fun saveAll(tasks: List<PersistedChapterDownloadTask>) = platformSync(lock) {
        writeEncrypted(json.encodeToString(tasks))
    }

    override fun save(task: PersistedChapterDownloadTask) = platformSync(lock) {
        val all = loadAll().associateBy { it.id }.toMutableMap()
        all[task.id] = task
        writeEncrypted(json.encodeToString(all.values.sortedBy { it.createdAtMillis }))
    }

    override fun delete(taskId: String) = platformSync(lock) {
        writeEncrypted(json.encodeToString(loadAll().filterNot { it.id == taskId }))
    }

    override fun clear() = platformSync(lock) {
        writeEncrypted("[]")
    }

    private fun writeEncrypted(json: String) {
        val encrypted = cipher.encrypt(json.toByteArray(Charsets.UTF_8))
        file.writeBytesAtomic(encrypted)
    }

}
