package com.jmcomiccu.feature.reader

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.ReaderPage
import com.jmcomiccu.data.feed.TasteRepository
import com.jmcomiccu.data.feed.readingEngagement
import com.jmcomiccu.data.ReadingHistoryRepository
import com.jmcomiccu.data.ReadingRecord
import com.jmcomiccu.data.download.DownloadStatus
import com.jmcomiccu.data.download.OfflineLibrary
import com.jmcomiccu.data.stats.AlbumRef
import com.jmcomiccu.data.stats.ReadingClock
import com.jmcomiccu.data.stats.ReadingTimeRepository
import com.jmcomiccu.data.together.ReadingSpot
import kotlinx.coroutines.delay
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** State of the reader. */
@Immutable
data class ReaderUiState(
    val title: String = "",
    val chapters: List<ComicChapter> = emptyList(),
    val chapterId: String,
    val pages: List<ReaderPage> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
) {
    val chapterIndex: Int get() = chapters.indexOfFirst { it.id == chapterId }

    /** Current chapter; null for single-chapter albums. */
    val chapter: ComicChapter? get() = chapters.getOrNull(chapterIndex)?.takeIf { chapters.size > 1 }
    val previous: ComicChapter? get() = chapterIndex.takeIf { it > 0 }?.let { chapters[it - 1] }
    val next: ComicChapter? get() = chapterIndex.takeIf { it >= 0 }?.let { chapters.getOrNull(it + 1) }
}

/** Album fields used by the reader and the history. */
private data class AlbumInfo(
    val title: String,
    val coverUrl: String,
    val author: String,
    val chapters: List<ComicChapter>,
)

/**
 * Loads the pages of one chapter and the chapter list of its album, and keeps the reading position.
 * Downloaded chapters are read from [offline]; the album falls back to its download record when offline.
 */
@OptIn(FlowPreview::class)
class ReaderViewModel(
    private val comics: ComicSource,
    private val history: ReadingHistoryRepository,
    private val offline: OfflineLibrary,
    private val albumId: String,
    chapterId: String,
    private val taste: TasteRepository? = null,
    private val readingTime: ReadingTimeRepository? = null,
    private val readingClock: ReadingClock = ReadingClock(),
) : ViewModel() {
    private val state = MutableStateFlow(ReaderUiState(chapterId = chapterId))
    private val position = MutableStateFlow<ReadingSpot?>(
        history.progress(albumId)
            ?.takeIf { it.chapterId == chapterId }
            ?.let { ReadingSpot(chapterId, it.page) },
    )
    private var album: AlbumInfo? = null
    private var pagesJob: Job? = null
    private var pendingMillis = 0L
    private var pendingPages = 0
    private var sessionCounted = false
    private var readMillis = 0L
    private var furthest = 0.0
    private var reportedEngagement = 0.0

    val uiState: StateFlow<ReaderUiState> = state.asStateFlow()

    /** Visible page; null until one has been shown. */
    val spot: StateFlow<ReadingSpot?> = position.asStateFlow()

    init {
        viewModelScope.launch {
            val info = loadAlbum() ?: return@launch
            album = info
            state.update { it.copy(title = info.title, chapters = info.chapters) }
            position.value?.let(::save)
        }
        viewModelScope.launch {
            position.filterNotNull().debounce(SaveDelayMillis).collect(::save)
        }
        if (readingTime != null || taste != null) {
            viewModelScope.launch {
                while (true) {
                    delay(TimeFlushMillis)
                    flushTime()
                }
            }
        }
        loadPages(chapterId)
    }

    /** Page to show first for [chapterId]: the last visible page of it, or the first page. */
    fun startPage(chapterId: String): Int = position.value?.takeIf { it.chapterId == chapterId }?.page ?: 0

    /** Records the page in the middle of the screen. */
    fun onPageVisible(chapterId: String, page: Int) {
        if (chapterId != state.value.chapterId) return
        val previous = position.value
        if (previous != null && (previous.chapterId != chapterId || previous.page != page)) {
            pendingPages++
            readingClock.activity()
        }
        position.value = ReadingSpot(chapterId, page)
    }

    /** Starts counting reading time while the reader is on screen. */
    fun onResume() = readingClock.resume()

    /** Stops counting reading time and stores what was counted. */
    fun onPause() {
        readingClock.pause()
        flushTime()
    }

    /** Keeps the reading time running after a touch or an automatic scroll step. */
    fun onActivity() = readingClock.activity()

    /** Switches to another chapter of the album. */
    fun openChapter(chapterId: String) {
        if (chapterId == state.value.chapterId) return
        state.update { it.copy(chapterId = chapterId, pages = emptyList(), loading = true, error = null) }
        position.value = ReadingSpot(chapterId, 0)
        loadPages(chapterId)
    }

    /** Switches to the chapter of [spot] and shows its page first. */
    fun openAt(spot: ReadingSpot) {
        if (spot.chapterId == state.value.chapterId) return
        openChapter(spot.chapterId)
        position.value = spot
    }

    /** Loads the current chapter again after an error. */
    fun retry() {
        state.update { it.copy(loading = true, error = null) }
        loadPages(state.value.chapterId)
    }

    override fun onCleared() {
        position.value?.let(::save)
        readingClock.pause()
        flushTime()
    }

    private fun flushTime() {
        val drained = readingClock.drain()
        pendingMillis += drained
        readMillis += drained
        reportEngagement()
        val repository = readingTime ?: return
        val album = album ?: return
        if (pendingMillis < MinFlushMillis && pendingPages == 0) return
        repository.add(
            album = AlbumRef(albumId, album.title, album.coverUrl, album.author),
            millis = pendingMillis,
            pages = pendingPages,
            newSession = !sessionCounted,
        )
        sessionCounted = true
        pendingMillis = 0L
        pendingPages = 0
    }

    /** Sends the growth of [readingEngagement] since the last report to the taste profile. */
    private fun reportEngagement() {
        val taste = taste ?: return
        val current = state.value
        val page = position.value?.takeIf { it.chapterId == current.chapterId }?.page ?: 0
        if (current.pages.isNotEmpty()) furthest = maxOf(furthest, (page + 1).toDouble() / current.pages.size)
        val target = readingEngagement(readMillis, furthest)
        if (target - reportedEngagement < MinEngagementStep) return
        taste.engaged(albumId, target - reportedEngagement)
        reportedEngagement = target
    }

    private fun save(at: ReadingSpot) {
        val album = album ?: return
        val chapters = album.chapters
        val chapter = chapters.firstOrNull { it.id == at.chapterId }
        history.record(
            ReadingRecord(
                albumId = albumId,
                title = album.title,
                coverUrl = album.coverUrl,
                author = album.author,
                chapterId = at.chapterId,
                chapterNumber = chapter?.number?.takeIf { chapters.size > 1 },
                chapterName = chapter?.name?.takeIf { chapters.size > 1 },
                page = at.page,
                pageCount = state.value.pages.size.takeIf { state.value.chapterId == at.chapterId } ?: 0,
            ),
        )
    }

    private fun loadPages(chapterId: String) {
        pagesJob?.cancel()
        pagesJob = viewModelScope.launch {
            val outcome = offline.offlineChapter(chapterId)?.let { Outcome.Ok(it) } ?: comics.chapter(chapterId)
            state.update { current ->
                if (current.chapterId != chapterId) return@update current
                when (outcome) {
                    is Outcome.Ok -> {
                        current.copy(pages = outcome.value.pages, loading = false, error = null)
                    }
                    is Outcome.Err -> current.copy(loading = false, error = outcome.message)
                }
            }
        }
    }

    private suspend fun loadAlbum(): AlbumInfo? {
        val online = comics.detail(albumId) as? Outcome.Ok
        if (online != null) {
            val detail = online.value
            return AlbumInfo(detail.title, detail.coverUrl, detail.authors.firstOrNull().orEmpty(), detail.chapters)
        }
        val stored = offline.album(albumId) ?: return null
        val chapters = if (stored.multiChapter) {
            stored.chapters
                .filter { it.status == DownloadStatus.Done }
                .map { ComicChapter(it.chapterId, it.number, it.name) }
        } else {
            emptyList()
        }
        return AlbumInfo(stored.title, stored.coverUrl, stored.author, chapters)
    }

    private companion object {
        const val SaveDelayMillis = 600L
        const val TimeFlushMillis = 15_000L
        const val MinFlushMillis = 1_000L
        const val MinEngagementStep = 0.1
    }
}
