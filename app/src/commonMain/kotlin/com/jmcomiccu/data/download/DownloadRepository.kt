package com.jmcomiccu.data.download

import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.comic.ComicDetail
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.ReaderChapter
import com.jmcomiccu.comic.ReaderPage
import com.jmcomiccu.data.TextStore
import com.jmcomiccu.platform.AppEnvironment
import com.jmcomiccu.platform.AtomicInt
import com.jmcomiccu.platform.platformSync
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.platform.deleteQuietly
import io.kazusa.jmcomic.core.platform.ensureDirectory
import io.kazusa.jmcomic.core.platform.existsFile
import io.kazusa.jmcomic.core.platform.fileSizeOrZero
import io.kazusa.jmcomic.core.platform.isDirectoryFile
import io.kazusa.jmcomic.core.platform.isRegularFileFile
import io.kazusa.jmcomic.core.platform.listChildren
import io.kazusa.jmcomic.core.platform.readTextOrNull
import io.kazusa.jmcomic.core.platform.writeBytesAtomic
import io.kazusa.jmcomic.core.platform.writeText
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
import okio.Path

class DownloadRepository(
    private val source: ComicSource,
    private val fetcher: PageFetcher,
    private val root: Path,
    private val index: TextStore,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.Default,
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
    private val pageConcurrency: () -> Int = { DefaultPageConcurrency },
    private val coverHeaders: Map<String, String> = emptyMap(),
    private val networkAllowed: StateFlow<Boolean> = MutableStateFlow(true),
) : OfflineLibrary {
    private val state = MutableStateFlow(decode(index.read()).map(::interrupted))
    private var worker: Job? = null
    private var running: RunningChapter? = null

    val albums: StateFlow<List<AlbumDownload>> = state.asStateFlow()

    val waitingForNetwork: StateFlow<Boolean> = combine(networkAllowed, state) { allowed, albums ->
        !allowed && albums.any { it.waiting }
    }.stateIn(scope, SharingStarted.Eagerly, false)

    init {
        scope.launch {
            networkAllowed.collect { allowed -> if (!allowed) cancelRunning { true } }
        }
    }

    override fun album(albumId: String): AlbumDownload? = state.value.firstOrNull { it.albumId == albumId }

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

    fun pause(albumId: String, chapterId: String? = null) {
        setStatus(albumId, chapterId, from = setOf(DownloadStatus.Queued, DownloadStatus.Running), to = DownloadStatus.Paused)
        cancelRunning { it.albumId == albumId && (chapterId == null || it.chapterId == chapterId) }
    }

    fun resume(albumId: String, chapterId: String? = null) {
        setStatus(albumId, chapterId, from = setOf(DownloadStatus.Paused, DownloadStatus.Failed), to = DownloadStatus.Queued)
        kick()
    }

    fun pauseAll() = state.value.forEach { pause(it.albumId) }

    fun resumeAll() = state.value.forEach { resume(it.albumId) }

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
                albumDir.deleteTree()
            } else {
                chapterIds.orEmpty().forEach { albumDir.child(safeName(it)).deleteTree() }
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
                JsonFormat.decodeFromString(PagesSerializer, dir.child(ManifestName).readTextOrNull().orEmpty())
            }.getOrNull() ?: return@withContext null
            val files = pages.map { dir.child(it.file) }
            if (files.any { !it.isRegularFileFile() }) return@withContext null
            ReaderChapter(
                chapterId = chapterId,
                pages = pages.mapIndexed { position, page ->
                    val file = files[position]
                    ReaderPage(index = position, url = "file://" + file.toString(), plan = page.plan(), headers = emptyMap())
                },
            )
        }
    }

    suspend fun exportEntries(albumId: String): List<ExportEntry> = withContext(io) {
        val album = album(albumId) ?: return@withContext emptyList()
        val albumFolder = exportName(album.title.ifBlank { "JM$albumId" })
        album.chapters
            .filter { it.status == DownloadStatus.Done }
            .sortedBy { it.number }
            .flatMap { chapter ->
                val dir = chapterDir(albumId, chapter.chapterId)
                val pages = runCatching {
                    JsonFormat.decodeFromString(PagesSerializer, dir.child(ManifestName).readTextOrNull().orEmpty())
                }.getOrNull().orEmpty()
                val folder = if (album.multiChapter) listOf(albumFolder, chapterFolder(chapter)) else listOf(albumFolder)
                pages.mapIndexedNotNull { position, page ->
                    dir.child(page.file).takeIf { it.isRegularFileFile() }?.let { file ->
                        ExportEntry(folder, (position + 1).toString().padStart(4, '0'), file, page.plan())
                    }
                }
            }
    }

    fun coverFile(albumId: String): Path? = albumDir(albumId).child(CoverName).takeIf { it.isRegularFileFile() }

    suspend fun albumSizes(): Map<String, Long> = withContext(io) {
        state.value.associate { album -> album.albumId to albumDir(album.albumId).treeSize() }
    }

    suspend fun freeBytes(): Long = withContext(io) {
        root.ensureDirectory()
        AppEnvironment.freeDiskBytes(root.toString())
    }

    suspend fun albumBytes(albumId: String): Long = withContext(io) {
        albumDir(albumId).treeSize()
    }

    private fun kick() = platformSync(this) {
        if (worker == null) worker = scope.launch(io) { work() }
    }

    private suspend fun work() {
        while (true) {
            networkAllowed.first { it }
            val next = platformSync(this) {
                nextQueued() ?: run {
                    worker = null
                    null
                }
            } ?: return
            val job = scope.launch(io) { download(next.first, next.second) }
            platformSync(this) { running = RunningChapter(next.first, next.second, job) }
            job.join()
            platformSync(this) { running = null }
            updateChapter(next.first, next.second, persist = true) {
                if (it.status == DownloadStatus.Running) it.copy(status = DownloadStatus.Queued) else it
            }
        }
    }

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
            val dir = chapterDir(albumId, chapterId).apply { ensureDirectory() }
            val stored = pages.map { StoredPage.of(pageFileName(it), it.plan) }
            val done = AtomicInt(stored.count { dir.child(it.file).fileSizeOrZero() > 0L })
            updateChapter(albumId, chapterId) { it.copy(total = pages.size, done = done.get()) }
            val permits = Semaphore(pageConcurrency().coerceIn(1, MaxPageConcurrency))
            coroutineScope {
                pages.zip(stored).map { (page, entry) ->
                    async {
                        val file = dir.child(entry.file)
                        if (file.fileSizeOrZero() > 0L) return@async
                        permits.withPermit {
                            if (!networkAllowed.value) throw NetworkPaused()
                            file.writeBytesAtomic(fetchWithRetry(page.url, page.headers))
                        }
                        val count = done.incrementAndGet()
                        updateChapter(albumId, chapterId) { it.copy(done = count) }
                    }
                }.awaitAll()
            }
            dir.child(ManifestName).writeText(JsonFormat.encodeToString(PagesSerializer, stored))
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
        val file = albumDir(albumId).child(CoverName)
        if (file.fileSizeOrZero() > 0L) return
        networkAllowed.first { it }
        val bytes = runCatching { fetcher.fetch(url, coverHeaders) }.getOrNull() ?: return
        if (album(albumId) == null) return
        runCatching { file.writeBytesAtomic(bytes) }
    }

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

    private fun cancelRunning(match: (RunningChapter) -> Boolean): Job? = platformSync(this) {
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
        if (persist) platformSync(index) { index.write(JsonFormat.encodeToString(AlbumsSerializer, next)) }
    }

    private fun albumDir(albumId: String) = root.child(safeName(albumId))

    private fun chapterDir(albumId: String, chapterId: String) = albumDir(albumId).child(safeName(chapterId))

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

        private fun interrupted(album: AlbumDownload): AlbumDownload = album.copy(
            chapters = album.chapters.map { if (it.waiting) it.copy(status = DownloadStatus.Paused) else it },
        )

        internal fun exportName(name: String): String =
            name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim().trimEnd('.').take(80).ifBlank { "_" }

        private fun chapterFolder(chapter: ChapterDownload): String =
            exportName(chapter.number.toString().padStart(3, '0') + (chapter.name?.let { " $it" } ?: ""))

        private fun safeName(id: String): String = id.replace(Regex("[^A-Za-z0-9._-]"), "_")

        private fun pageFileName(page: ReaderPage): String {
            val extension = page.plan.extension?.trimStart('.')?.takeIf { it.matches(Regex("[A-Za-z0-9]{1,5}")) } ?: "img"
            return page.index.toString().padStart(4, '0') + "." + extension
        }
    }
}

private fun Path.deleteTree() {
    if (isDirectoryFile()) listChildren().forEach { it.deleteTree() }
    deleteQuietly()
}

private fun Path.treeSize(): Long {
    if (isRegularFileFile()) return fileSizeOrZero()
    if (!isDirectoryFile()) return 0L
    return listChildren().sumOf { it.treeSize() }
}
