package com.jmcomiccu.data

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Last read position of one album. */
@Immutable
@Serializable
data class ReadingRecord(
    val albumId: String,
    val title: String,
    val coverUrl: String,
    val author: String = "",
    val chapterId: String,
    /** Chapter number; null for single-chapter albums. */
    val chapterNumber: Int? = null,
    val chapterName: String? = null,
    /** Zero-based page index. */
    val page: Int = 0,
    val pageCount: Int = 0,
    val updatedAt: Long = 0L,
)

/** Reading history on this device, newest first. */
class ReadingHistoryRepository(
    private val store: TextStore,
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
    private val limit: Int = DefaultLimit,
) {
    private val mutable = MutableStateFlow(decode(store.read()))

    val records: StateFlow<List<ReadingRecord>> = mutable.asStateFlow()

    /** Last position in [albumId], if any. */
    fun progress(albumId: String): ReadingRecord? = mutable.value.firstOrNull { it.albumId == albumId }

    /** Stores [record] as the newest entry, replacing the older entry of the same album. */
    fun record(record: ReadingRecord) = write { records ->
        (listOf(record.copy(updatedAt = clock())) + records.filterNot { it.albumId == record.albumId }).take(limit)
    }

    /**
     * Adds [incoming] records: an album keeps the newer of its two records.
     * Returns the number of albums that were not in the history before.
     */
    fun merge(incoming: List<ReadingRecord>): Int {
        var added = 0
        write { records ->
            val known = records.map { it.albumId }.toSet()
            added = incoming.map { it.albumId }.distinct().count { it.isNotBlank() && it !in known }
            (records + incoming.filter { it.albumId.isNotBlank() })
                .groupBy { it.albumId }
                .map { (_, entries) -> entries.maxBy { it.updatedAt } }
                .sortedByDescending { it.updatedAt }
                .take(limit)
        }
        return added
    }

    fun remove(albumId: String) = write { records -> records.filterNot { it.albumId == albumId } }

    fun clear() = write { emptyList() }

    private fun write(transform: (List<ReadingRecord>) -> List<ReadingRecord>) {
        mutable.update(transform)
        store.write(JsonFormat.encodeToString(Serializer, mutable.value))
    }

    private fun decode(text: String?): List<ReadingRecord> =
        text?.let { runCatching { JsonFormat.decodeFromString(Serializer, it) }.getOrNull() }.orEmpty()

    private companion object {
        const val DefaultLimit = 300
        val Serializer = ListSerializer(ReadingRecord.serializer())
        val JsonFormat = Json { ignoreUnknownKeys = true }
    }
}
