package com.jmcomiccu.data.shelf

import com.jmcomiccu.platform.platformSync

import androidx.compose.runtime.Immutable
import com.jmcomiccu.comic.ComicDetail
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.data.TextStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Album kept on the bookshelf, with the chapter count used to find new chapters. */
@Immutable
@Serializable
data class ShelfAlbum(
    val albumId: String,
    val title: String,
    val coverUrl: String,
    val author: String = "",
    /** Group name; empty for the default group. */
    val group: String = "",
    val addedAt: Long = 0L,
    val chapterCount: Int = 0,
    /** Chapter count when the album was last opened. */
    val seenChapterCount: Int = 0,
    /** Time new chapters were last found. */
    val updatedAt: Long = 0L,
) {
    val newChapters: Int get() = (chapterCount - seenChapterCount).coerceAtLeast(0)
}

/** Bookshelf albums and the user-defined group order. */
@Immutable
@Serializable
data class Bookshelf(
    val albums: List<ShelfAlbum> = emptyList(),
    val groups: List<String> = emptyList(),
    val checkedAt: Long = 0L,
) {
    val updateCount: Int get() = albums.count { it.newChapters > 0 }

    fun album(albumId: String): ShelfAlbum? = albums.firstOrNull { it.albumId == albumId }

    /** Albums of [group], or all albums when [group] is null; albums with new chapters first. */
    fun albumsIn(group: String?): List<ShelfAlbum> = albums
        .filter { group == null || it.group == group }
        .sortedWith(compareByDescending<ShelfAlbum> { it.newChapters > 0 }.thenByDescending { maxOf(it.updatedAt, it.addedAt) })
}

/** Progress of an update check. */
@Immutable
data class ShelfCheck(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val found: Int = 0,
    val failed: Int = 0,
)

/** Local bookshelf with groups; checks the albums for new chapters through [source]. */
class BookshelfRepository(
    private val source: ComicSource,
    private val store: TextStore,
    private val scope: CoroutineScope,
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
    private val concurrency: Int = DefaultConcurrency,
    private val requestGapMillis: Long = DefaultRequestGapMillis,
) {
    private val state = MutableStateFlow(decode(store.read()))
    private val progress = MutableStateFlow(ShelfCheck())
    private var checkJob: Job? = null

    val shelf: StateFlow<Bookshelf> = state.asStateFlow()
    val check: StateFlow<ShelfCheck> = progress.asStateFlow()

    fun contains(albumId: String): Boolean = state.value.album(albumId) != null

    /** Adds [detail] to [group]; an album already on the shelf moves to [group]. */
    fun add(detail: ComicDetail, group: String = "") {
        val now = clock()
        val target = group.takeIf { it in state.value.groups }.orEmpty()
        edit { shelf ->
            val existing = shelf.album(detail.id)
            val album = (existing ?: ShelfAlbum(albumId = detail.id, title = detail.title, coverUrl = detail.coverUrl, addedAt = now))
                .copy(
                    title = detail.title,
                    coverUrl = detail.coverUrl,
                    author = detail.authors.firstOrNull().orEmpty(),
                    group = target,
                    chapterCount = detail.chapters.size,
                    seenChapterCount = detail.chapters.size,
                )
            shelf.copy(albums = listOf(album) + shelf.albums.filterNot { it.albumId == detail.id })
        }
    }

    fun remove(albumId: String) = edit { shelf -> shelf.copy(albums = shelf.albums.filterNot { it.albumId == albumId }) }

    fun move(albumId: String, group: String) = edit { shelf ->
        val target = group.takeIf { it in shelf.groups }.orEmpty()
        shelf.copy(albums = shelf.albums.map { if (it.albumId == albumId) it.copy(group = target) else it })
    }

    /** Removes every album of [albumIds]. */
    fun removeAll(albumIds: Set<String>) = edit { shelf -> shelf.copy(albums = shelf.albums.filterNot { it.albumId in albumIds }) }

    /** Moves every album of [albumIds] to [group]. */
    fun moveAll(albumIds: Set<String>, group: String) = edit { shelf ->
        val target = group.takeIf { it in shelf.groups }.orEmpty()
        shelf.copy(albums = shelf.albums.map { if (it.albumId in albumIds) it.copy(group = target) else it })
    }

    /** Marks the new chapters of [albumIds] as seen. */
    fun markSeen(albumIds: Set<String>) = edit { shelf ->
        shelf.copy(albums = shelf.albums.map { if (it.albumId in albumIds) it.copy(seenChapterCount = it.chapterCount) else it })
    }

    /** Records an opened album: its details are refreshed and its new chapters count as seen. */
    fun seen(detail: ComicDetail) {
        if (!contains(detail.id)) return
        edit { shelf ->
            shelf.copy(
                albums = shelf.albums.map {
                    if (it.albumId != detail.id) return@map it
                    it.copy(
                        title = detail.title,
                        coverUrl = detail.coverUrl,
                        chapterCount = detail.chapters.size,
                        seenChapterCount = detail.chapters.size,
                    )
                },
            )
        }
    }

    /** Adds a group; returns false for a blank or existing name. */
    fun addGroup(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty() || clean in state.value.groups) return false
        edit { it.copy(groups = it.groups + clean) }
        return true
    }

    /** Renames a group and moves its albums; returns false for a blank or existing name. */
    fun renameGroup(old: String, new: String): Boolean {
        val clean = new.trim()
        if (clean.isEmpty() || clean == old || clean in state.value.groups || old !in state.value.groups) return false
        edit { shelf ->
            shelf.copy(
                groups = shelf.groups.map { if (it == old) clean else it },
                albums = shelf.albums.map { if (it.group == old) it.copy(group = clean) else it },
            )
        }
        return true
    }

    /** Deletes a group; its albums move to the default group. */
    fun deleteGroup(name: String) = edit { shelf ->
        shelf.copy(
            groups = shelf.groups - name,
            albums = shelf.albums.map { if (it.group == name) it.copy(group = "") else it },
        )
    }

    /** Moves a group [offset] places in the group order. */
    fun moveGroup(name: String, offset: Int) = edit { shelf ->
        val from = shelf.groups.indexOf(name)
        if (from < 0) return@edit shelf
        val to = (from + offset).coerceIn(0, shelf.groups.lastIndex)
        if (to == from) return@edit shelf
        val groups = shelf.groups.toMutableList().apply { add(to, removeAt(from)) }
        shelf.copy(groups = groups)
    }

    /** Shelf as JSON text for a backup file. */
    fun exportJson(): String = JsonFormat.encodeToString(ShelfBackup.serializer(), ShelfBackup(shelf = state.value))

    /**
     * Merges a backup made by [exportJson]: missing groups and albums are added, albums already on the shelf stay.
     * Returns the number of added albums, or null when [text] is not a shelf backup.
     */
    fun importJson(text: String): Int? {
        val backup = runCatching { JsonFormat.decodeFromString(ShelfBackup.serializer(), text) }.getOrNull()
            ?.takeIf { it.format == ShelfBackup.Format }
            ?: return null
        return merge(backup.shelf)
    }

    /** Adds the groups and albums of [incoming] that are missing; albums already on the shelf stay. Returns the number of added albums. */
    fun merge(incoming: Bookshelf): Int {
        var added = 0
        edit { shelf ->
            val groups = (shelf.groups + incoming.groups.map { it.trim() }.filter { it.isNotEmpty() }).distinct()
            val known = shelf.albums.map { it.albumId }.toSet()
            val fresh = incoming.albums
                .filter { it.albumId.isNotBlank() && it.albumId !in known }
                .distinctBy { it.albumId }
                .map { it.copy(group = it.group.takeIf { group -> group in groups }.orEmpty()) }
            added = fresh.size
            shelf.copy(albums = shelf.albums + fresh, groups = groups)
        }
        return added
    }

    /** Checks the shelf for new chapters unless a check is running. */
    fun checkUpdates() {
        platformSync(this) {
            if (checkJob?.isActive == true) return
            checkJob = scope.launch { runCheck() }
        }
    }

    /** Checks for new chapters when the last check is older than [CheckIntervalMillis]. */
    fun onForeground() {
        val shelf = state.value
        if (shelf.albums.isEmpty()) return
        if (clock() - shelf.checkedAt >= CheckIntervalMillis) checkUpdates()
    }

    private suspend fun runCheck() {
        val albums = state.value.albums
        progress.value = ShelfCheck(running = true, total = albums.size)
        val permits = Semaphore(concurrency.coerceAtLeast(1))
        coroutineScope {
            albums.map { album ->
                async {
                    permits.withPermit {
                        val outcome = try {
                            source.detail(album.albumId)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            Outcome.Err(error.message.orEmpty())
                        }
                        when (outcome) {
                            is Outcome.Ok -> record(outcome.value)
                            is Outcome.Err -> progress.update { it.copy(failed = it.failed + 1) }
                        }
                        progress.update { it.copy(done = it.done + 1) }
                        delay(requestGapMillis)
                    }
                }
            }.awaitAll()
        }
        edit { it.copy(checkedAt = clock()) }
        progress.update { it.copy(running = false) }
    }

    private fun record(detail: ComicDetail) {
        val count = detail.chapters.size
        var found = false
        edit { shelf ->
            shelf.copy(
                albums = shelf.albums.map {
                    if (it.albumId != detail.id) return@map it
                    found = count > it.chapterCount && it.chapterCount > 0
                    it.copy(
                        title = detail.title,
                        coverUrl = detail.coverUrl,
                        chapterCount = count,
                        seenChapterCount = if (it.chapterCount == 0) count else it.seenChapterCount,
                        updatedAt = if (found) clock() else it.updatedAt,
                    )
                },
            )
        }
        if (found) progress.update { it.copy(found = it.found + 1) }
    }

    private fun edit(transform: (Bookshelf) -> Bookshelf) {
        val next = state.updateAndGet(transform)
        platformSync(store) { store.write(JsonFormat.encodeToString(Bookshelf.serializer(), next)) }
    }

    companion object {
        const val CheckIntervalMillis = 6L * 60L * 60L * 1000L
        private const val DefaultConcurrency = 2
        private const val DefaultRequestGapMillis = 400L
        private val JsonFormat = Json { ignoreUnknownKeys = true }

        /** Shelf stored as [text]; an empty shelf when it is missing or unreadable. */
        internal fun decode(text: String?): Bookshelf =
            text?.let { runCatching { JsonFormat.decodeFromString(Bookshelf.serializer(), it) }.getOrNull() } ?: Bookshelf()
    }
}

/** Backup file content of the bookshelf. */
@Serializable
data class ShelfBackup(val format: String = Format, val shelf: Bookshelf) {
    companion object {
        const val Format = "jmcomiccu-shelf-1"
    }
}

/** Order of the bookshelf grid. */
@Serializable
enum class ShelfSort {
    /** Albums with new chapters first, then the latest change. */
    Updates,

    /** Last added first. */
    Added,

    /** Last read first. */
    Read,

    /** By title. */
    Title,
}

/** [albums] in [sort] order; [lastRead] holds the last reading time of each album by id. */
fun sortShelf(albums: List<ShelfAlbum>, sort: ShelfSort, lastRead: Map<String, Long>): List<ShelfAlbum> = when (sort) {
    ShelfSort.Updates -> albums.sortedWith(
        compareByDescending<ShelfAlbum> { it.newChapters > 0 }.thenByDescending { maxOf(it.updatedAt, it.addedAt) },
    )
    ShelfSort.Added -> albums.sortedByDescending { it.addedAt }
    ShelfSort.Read -> albums.sortedWith(
        compareByDescending<ShelfAlbum> { lastRead[it.albumId] ?: 0L }.thenByDescending { it.addedAt },
    )
    ShelfSort.Title -> albums.sortedBy { it.title.lowercase() }
}
