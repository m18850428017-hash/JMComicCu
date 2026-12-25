package io.kazusa.jmcomic.core.download

import com.jmcomiccu.platform.platformSync

import io.kazusa.jmcomic.core.json.JmxJson
import io.kazusa.jmcomic.core.result.JmxError

import io.kazusa.jmcomic.core.platform.isRegularFileFile
import io.kazusa.jmcomic.core.platform.readTextOrNull
import io.kazusa.jmcomic.core.platform.toPathCompat
import io.kazusa.jmcomic.core.platform.writeTextAtomic
import okio.Path
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PersistedChapterDownloadTask(
    val id: String,
    val albumId: String,
    val chapterId: String,
    val shunt: String,
    val outputDirectory: String,
    val maxImages: Int? = null,
    val maxImageBytes: Long? = null,
    val state: String,
    val progressTotal: Int? = null,
    val progressCompleted: Int? = null,
    val progressFailed: Int? = null,
    val progressBytesWritten: Long? = null,
    val errorMessage: String? = null,

    val completedImageFileNames: List<String> = emptyList(),
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

interface ChapterDownloadTaskStore {
    fun loadAll(): List<PersistedChapterDownloadTask>
    fun saveAll(tasks: List<PersistedChapterDownloadTask>)
    fun save(task: PersistedChapterDownloadTask)
    fun delete(taskId: String)
    fun clear()
}

class InMemoryChapterDownloadTaskStore : ChapterDownloadTaskStore {
    private val lock = Any()
    private val tasks = linkedMapOf<String, PersistedChapterDownloadTask>()

    override fun loadAll(): List<PersistedChapterDownloadTask> = platformSync(lock) {
        tasks.values.toList()
    }

    override fun saveAll(tasks: List<PersistedChapterDownloadTask>) = platformSync(lock) {
        this.tasks.clear()
        tasks.forEach { this.tasks[it.id] = it }
    }

    override fun save(task: PersistedChapterDownloadTask) = platformSync(lock) {
        tasks[task.id] = task
    }

    override fun delete(taskId: String) {
        platformSync(lock) {
            tasks.remove(taskId)
        }
    }

    override fun clear() {
        platformSync(lock) {
            tasks.clear()
        }
    }
}

class FileChapterDownloadTaskStore(
    private val file: Path,
    private val json: Json = Json(JmxJson) { prettyPrint = true }
) : ChapterDownloadTaskStore {
    private val lock = Any()

    override fun loadAll(): List<PersistedChapterDownloadTask> = platformSync(lock) {
        if (!file.isRegularFileFile()) return emptyList()
        return runCatching {
            val text = file.readTextOrNull().orEmpty()
            if (text.isBlank()) emptyList()
            else json.decodeFromString<List<PersistedChapterDownloadTask>>(text)
        }.getOrDefault(emptyList())
    }

    override fun saveAll(tasks: List<PersistedChapterDownloadTask>) = platformSync(lock) {
        writeAll(tasks)
    }

    override fun save(task: PersistedChapterDownloadTask) = platformSync(lock) {
        val all = loadAll().associateBy { it.id }.toMutableMap()
        all[task.id] = task
        writeAll(all.values.sortedBy { it.createdAtMillis })
    }

    override fun delete(taskId: String) = platformSync(lock) {
        writeAll(loadAll().filterNot { it.id == taskId })
    }

    override fun clear() = platformSync(lock) {
        writeAll(emptyList())
    }

    private fun writeAll(tasks: List<PersistedChapterDownloadTask>) {
        file.writeTextAtomic(json.encodeToString(tasks))
    }
}

fun ChapterDownloadTaskSnapshot.toPersisted(
    completedImageFileNames: List<String> = emptyList()
): PersistedChapterDownloadTask {
    return PersistedChapterDownloadTask(
        id = id,
        albumId = spec.albumId,
        chapterId = spec.chapterId,
        shunt = spec.shunt,
        outputDirectory = spec.outputDirectory.toString(),
        maxImages = spec.maxImages,
        maxImageBytes = spec.maxImageBytes,
        state = state.name,
        progressTotal = progress?.total,
        progressCompleted = progress?.completed,
        progressFailed = progress?.failed,
        progressBytesWritten = progress?.bytesWritten,
        errorMessage = error?.message,
        completedImageFileNames = completedImageFileNames,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

fun PersistedChapterDownloadTask.toSnapshot(): ChapterDownloadTaskSnapshot {
    val path = outputDirectory.toPathCompat()
    val stateEnum = runCatching { ChapterDownloadTaskState.valueOf(state) }
        .getOrDefault(ChapterDownloadTaskState.Pending)

    val normalized = when (stateEnum) {
        ChapterDownloadTaskState.Running -> ChapterDownloadTaskState.Pending
        else -> stateEnum
    }
    return ChapterDownloadTaskSnapshot(
        id = id,
        spec = ChapterDownloadTaskSpec(
            albumId = albumId,
            chapterId = chapterId,
            shunt = shunt,
            outputDirectory = path,
            maxImages = maxImages,
            maxImageBytes = maxImageBytes
        ),
        state = normalized,
        progress = if (progressTotal != null) {
            ChapterDownloadProgress(
                total = progressTotal,
                completed = progressCompleted ?: 0,
                failed = progressFailed ?: 0,
                bytesWritten = progressBytesWritten ?: 0L
            )
        } else {
            null
        },
        error = errorMessage?.let { JmxError.Unknown(it) },
        report = null,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        completedImageFileNames = completedImageFileNames
    )
}
