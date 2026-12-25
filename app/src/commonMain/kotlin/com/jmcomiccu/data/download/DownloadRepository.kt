package com.jmcomiccu.data.download

import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.comic.ComicDetail
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.ReaderChapter
import com.jmcomiccu.comic.ReaderPage
import com.jmcomiccu.data.TextStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Offline copies of chapters under [root]: one folder per album and chapter, with the raw page files
 * and a page list. Chapters download one at a time, pages of a chapter [pageConcurrency] at a time,
 * and only while [networkAllowed] is true.
 */
class DownloadRepository(
    private val source: ComicSource,
    private val fetcher: PageFetcher,
    private val root: File,
    private val index: TextStore,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val pageConcurrency: () -> Int = { DefaultPageConcurrency },
    private val coverHeaders: Map<String, String> = emptyMap(),
    private val networkAllowed: StateFlow<Boolean> = MutableStateFlow(true),
) : OfflineLibrary {
    private val state = MutableStateFlow(decode(index.read()).map(::interrupted))
    private var worker: Job? = null
    private var running: RunningChapter? = null

    /** Albums with downloaded or queued chapters, newest first. */
    val albums: StateFlow<List<AlbumDownload>> = state.asStateFlow()

    /** True while chapters wait and the network may not be used. */
    val waitingForNetwork: StateFlow<Boolean> = combine(networkAllowed, state) { allowed, albums ->
        !allowed && albums.any { it.waiting }
    }.stateIn(scope, SharingStarted.Eagerly, false)

    init {
        scope.launch {
            networkAllowed.collect { allowed -> if (!allowed) cancelRunning { true } }
        }
    }

    override fun album(albumId: String): AlbumDownload? = state.value.firstOrNull { it.albumId == albumId }

    /** Queues [chapters] of [detail]; chapters already downloaded are kept. */
    fun enqueue(detail: ComicDetail, chapters: List<ComicChapter>) {
        if (chapters.isEmpty()) return
        val now = clock()
        edit { albums ->
            val existing = albums.firstOrNull { it.albumId == detail.id }
            val known = existing?.chapters.orEmpty().associateBy { it.chapterId }.toMutableMap()
            chapters.forEach { chapter ->
                val current = known[chapter.id]
                known[chapter.id] = when {
                    current == null -> ChapterDownload(chapter.id, chapter.number, chapter.name)
                    current.status == DownloadStatus.Done || current.waiting -> current
                    else -> current.copy(status = DownloadStatus.Queued, error = null)
                }
            }
            val album = AlbumDownload(
                albumId = detail.id,
                title = detail.title,
                coverUrl = detail.coverUrl,
                author = detail.authors.firstOrNull().orEmpty(),
                multiChapter = detail.chapters.size > 1,
                chapters = known.values.sortedBy { it.number },
                addedAt = existing?.addedAt ?: now,
                updatedAt = now,
            )
            listOf(album) + albums.filterNot { it.albumId == detail.id }
        }
        scope.launch(io) { saveCover(detail.id, detail.coverUrl) }
        kick()
    }

    /** Pauses the waiting chapters of [albumId], or only [chapterId]. */
    fun pause(albumId: String, chapterId: String? = null) {
        setStatus(albumId, chapterId, from = setOf(DownloadStatus.Queued, DownloadStatus.Running), to = DownloadStatus.Paused)
        cancelRunning { it.albumId == albumId && (chapterId == null || it.chapterId == chapterId) }
    }

    /** Queues the paused and failed chapters of [albumId], or only [chapterId]. */
    fun resume(albumId: String, chapterId: String? = null) {
        setStatus(albumId, chapterId, from = setOf(DownloadStatus.Paused, DownloadStatus.Failed), to = DownloadStatus.Queued)
        kick()
    }

    fun pauseAll() = state.value.forEach { pause(it.albumId) }

    fun resumeAll() = state.value.forEach { resume(it.albumId) }

    /** Removes [albumId], or only [chapterIds] of it, with their files. */
    fun delete(albumId: String, chapterIds: Set<String>? = null) {
        val job = cancelRunning { it.albumId == albumId && (chapterIds == null || it.chapterId in chapterIds) }
        edit { albums ->
            albums.mapNotNull { album ->
                when {
                    album.albumId != albumId -> album
                    chapterIds == null -> null
                    else -> album.copy(chapters = album.chapters.filterNot { it.chapterId in chapterIds })
                        .takeIf { it.chapters.isNotEmpty() }
                }
            }
        }
        val removeAlbum = album(albumId) == null
        scope.launch(io) {
            job?.join()
            val albumDir = albumDir(albumId)
            if (removeAlbum) {
                albumDir.deleteRecursively()
            } else {
                chapterIds.orEmpty().forEach { File(albumDir, safeName(it)).deleteRecursively() }
            }
        }
    }

    override suspend fun offlineChapter(chapterId: String): ReaderChapter? {
        val album = state.value.firstOrNull { album ->
            album.chapter(chapterId)?.status == DownloadStatus.Done
        } ?: return null
        return withContext(io) {
            val dir = chapterDir(album.albumId, chapterId)
            val pages = runCatching {
                JsonFormat.decodeFromString(PagesSerializer, File(dir, ManifestName).readText())
            }.getOrNull() ?: return@withContext null
            val files = pages.map { File(dir, it.file) }
            if (files.any { !it.isFile }) return@withContext null
            ReaderChapter(
                chapterId = chapterId,
                pages = pages.mapIndexed { position, page ->
                    ReaderPage(index = position, url = files[position].toURI().toString(), plan = page.plan(), headers = emptyMap())
                },
            )
        }
    }

    /** Stored files of the downloaded chapters of [albumId] in reading order, named for an export. */
    suspend fun exportEntries(albumId: String): List<ExportEntry> = withContext(io) {
        val album = album(albumId) ?: return@withContext emptyList()
        val albumFolder = exportName(album.title.ifBlank { "JM$albumId" })
        album.chapters
            .filter { it.status == DownloadStatus.Done }
            .sortedBy { it.number }
            .flatMap { chapter ->
                val dir = chapterDir(albumId, chapter.chapterId)
                val pages = runCatching {
                    JsonFormat.decodeFromString(PagesSerializer, File(dir, ManifestName).readText())
                }.getOrNull().orEmpty()
                val folder = if (album.multiChapter) listOf(albumFolder, chapterFolder(chapter)) else listOf(albumFolder)
                pages.mapIndexedNotNull { position, page ->
                    File(dir, page.file).takeIf { it.isFile }?.let { file ->
                        ExportEntry(folder, "%04d".format(position + 1), file, page.plan())
                    }
                }
            }
    }

    /** Stored cover of [albumId], if it was saved. */
    fun coverFile(albumId: String): File? = File(albumDir(albumId), CoverName).takeIf { it.isFile }

    /** Bytes used by each album folder, by album id. */
    suspend fun albumSizes(): Map<String, Long> = withContext(io) {
        state.value.associate { album -> album.albumId to albumDir(album.albumId).walkTopDown().filter { it.isFile }.sumOf { it.length() } }
    }

    /** Free bytes on the storage that holds the downloads. */
    suspend fun freeBytes(): Long = withContext(io) { root.apply { mkdirs() }.usableSpace }

    /** Bytes used by the files of [albumId]. */
    suspend fun albumBytes(albumId: String): Long = withContext(io) {
        albumDir(albumId).walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun kick() = synchronized(this) {
        if (worker == null) worker = scope.launch(io) { work() }
    }

    private suspend fun work() {
        while (true) {
            networkAllowed.first { it }
            val next = synchronized(this) {
                nextQueued() ?: run {
                    worker = null
                    null
                }
            } ?: return
            val job = scope.launch(io) { download(next.first, next.second) }
            synchronized(this) { running = RunningChapter(next.first, next.second, job) }
            job.join()
            synchronized(this) { running = null }
            updateChapter(next.first, next.second, persist = true) {
                if (it.status == DownloadStatus.Running) it.copy(status = DownloadStatus.Queued) else it
            }
        }
    }

    /** Marks the oldest queued chapter as running and returns its album and chapter ids. */
    private fun nextQueued(): Pair<String, String>? {
        val album = state.value.sortedBy { it.addedAt }
            .firstOrNull { album -> album.chapters.any { it.status == DownloadStatus.Queued } }
            ?: return null
        val chapter = album.chapters.first { it.status == DownloadStatus.Queued }
        updateChapter(album.albumId, chapter.chapterId, persist = true) {
            it.copy(status = DownloadStatus.Running, error = null)
        }
        return album.albumId to chapter.chapterId
    }

    private suspend fun download(albumId: String, chapterId: String) {
        try {
            val pages = when (val outcome = source.chapter(chapterId)) {
                is Outcome.Ok -> outcome.value.pages
                is Outcome.Err -> throw DownloadFailure(outcome.message)
            }
            if (pages.isEmpty()) throw DownloadFailure("")
            val dir = chapterDir(albumId, chapterId).apply { mkdirs() }
            val stored = pages.map { StoredPage.of(pageFileName(it), it.plan) }
            val done = AtomicInteger(stored.count { File(dir, it.file).length() > 0L })
            updateChapter(albumId, chapterId) { it.copy(total = pages.size, done = done.get()) }
            val permits = Semaphore(pageConcurrency().coerceIn(1, MaxPageConcurrency))
            coroutineScope {
                pages.zip(stored).map { (page, entry) ->
                    async {
                        val file = File(dir, entry.file)
                        if (file.length() > 0L) return@async
                        permits.withPermit {
                            if (!networkAllowed.value) throw NetworkPaused()
                            writeFile(file, fetchWithRetry(page.url, page.headers))
                        }
                        val count = done.incrementAndGet()
                        updateChapter(albumId, chapterId) { it.copy(done = count) }
                    }
                }.awaitAll()
            }
            File(dir, ManifestName).writeText(JsonFormat.encodeToString(PagesSerializer, stored))
            finish(albumId, chapterId) { it.copy(status = DownloadStatus.Done, done = pages.size, error = null) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            finish(albumId, chapterId) { it.copy(status = DownloadStatus.Failed, error = error.message.orEmpty()) }
        }
    }

    private suspend fun fetchWithRetry(url: String, headers: Map<String, String>): ByteArray {
        var attempt = 0
        while (true) {
            try {
                return fetcher.fetch(url, headers).also { if (it.isEmpty()) throw DownloadFailure("") }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                attempt++
                if (attempt >= Attempts) throw error
                delay(RetryDelayMillis * attempt)
            }
        }
    }

    private suspend fun saveCover(albumId: String, url: String) {
        if (url.isBlank()) return
        val file = File(albumDir(albumId), CoverName)
        if (file.length() > 0L) return
        networkAllowed.first { it }
        val bytes = runCatching { fetcher.fetch(url, coverHeaders) }.getOrNull() ?: return
        if (album(albumId) == null) return
        runCatching {
            file.parentFile?.mkdirs()
            writeFile(file, bytes)
        }
    }

    /** Applies [transform] to a running chapter; a chapter paused or removed meanwhile is left alone. */
    private fun finish(albumId: String, chapterId: String, transform: (ChapterDownload) -> ChapterDownload) {
        updateChapter(albumId, chapterId, persist = true) {
            if (it.status == DownloadStatus.Running) transform(it) else it
        }
    }

    private fun setStatus(albumId: String, chapterId: String?, from: Set<DownloadStatus>, to: DownloadStatus) {
        edit { albums ->
            albums.map { album ->
                if (album.albumId != albumId) return@map album
                album.copy(
                    chapters = album.chapters.map {
                        if ((chapterId == null || it.chapterId == chapterId) && it.status in from) {
                            it.copy(status = to, error = if (to == DownloadStatus.Queued) null else it.error)
                        } else {
                            it
                        }
                    },
                )
            }
        }
    }

    private fun cancelRunning(match: (RunningChapter) -> Boolean): Job? = synchronized(this) {
        running?.takeIf(match)?.job?.also { it.cancel() }
    }

    private fun updateChapter(
        albumId: String,
        chapterId: String,
        persist: Boolean = false,
        transform: (ChapterDownload) -> ChapterDownload,
    ) {
        edit(persist) { albums ->
            albums.map { album ->
                if (album.albumId != albumId) return@map album
                album.copy(chapters = album.chapters.map { if (it.chapterId == chapterId) transform(it) else it })
            }
        }
    }

    private fun edit(persist: Boolean = true, transform: (List<AlbumDownload>) -> List<AlbumDownload>) {
        val next = state.updateAndGet(transform)
        if (persist) synchronized(index) { index.write(JsonFormat.encodeToString(AlbumsSerializer, next)) }
    }

    private fun albumDir(albumId: String) = File(root, safeName(albumId))

    private fun chapterDir(albumId: String, chapterId: String) = File(albumDir(albumId), safeName(chapterId))

    private class RunningChapter(val albumId: String, val chapterId: String, val job: Job)

    private class DownloadFailure(message: String) : Exception(message)

    private class NetworkPaused : CancellationException("network")

    companion object {
        const val DefaultPageConcurrency = 3
        const val MaxPageConcurrency = 8
        private const val Attempts = 3
        private const val RetryDelayMillis = 800L
        private const val ManifestName = "pages.json"
        private const val CoverName = "cover"
        private val JsonFormat = Json { ignoreUnknownKeys = true }
        private val AlbumsSerializer = ListSerializer(AlbumDownload.serializer())
        private val PagesSerializer = ListSerializer(StoredPage.serializer())

        private fun decode(text: String?): List<AlbumDownload> =
            text?.let { runCatching { JsonFormat.decodeFromString(AlbumsSerializer, it) }.getOrNull() }.orEmpty()

        /** Chapters left waiting by a previous run become paused. */
        private fun interrupted(album: AlbumDownload): AlbumDownload = album.copy(
            chapters = album.chapters.map { if (it.waiting) it.copy(status = DownloadStatus.Paused) else it },
        )

        /** [name] without characters that file systems reject. */
        internal fun exportName(name: String): String =
            name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim().trimEnd('.').take(80).ifBlank { "_" }

        private fun chapterFolder(chapter: ChapterDownload): String =
            exportName("%03d".format(chapter.number) + (chapter.name?.let { " $it" } ?: ""))

        private fun safeName(id: String): String = id.replace(Regex("[^A-Za-z0-9._-]"), "_")

        private fun pageFileName(page: ReaderPage): String {
            val extension = page.plan.extension?.trimStart('.')?.takeIf { it.matches(Regex("[A-Za-z0-9]{1,5}")) } ?: "img"
            return "%04d.%s".format(page.index, extension)
        }

        private fun writeFile(file: File, bytes: ByteArray) {
            val temp = File(file.parentFile, file.name + ".part")
            temp.writeBytes(bytes)
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
        }
    }
}

