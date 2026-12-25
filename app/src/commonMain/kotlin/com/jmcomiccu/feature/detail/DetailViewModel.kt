package com.jmcomiccu.feature.detail

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.comic.AccountSource
import com.jmcomiccu.comic.ComicDetail
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.data.AccountRepository
import com.jmcomiccu.data.ReadingHistoryRepository
import com.jmcomiccu.data.feed.AlbumFeatures
import com.jmcomiccu.data.feed.TasteRepository
import com.jmcomiccu.data.feed.TasteSignal
import com.jmcomiccu.data.feed.TitleKeywords
import com.jmcomiccu.data.ReadingRecord
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** State of the album detail page. */
@Immutable
data class DetailUiState(
    val detail: ComicDetail? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val favorite: Boolean = false,
    val liked: Boolean = false,
    val favoriteBusy: Boolean = false,
    val likeBusy: Boolean = false,
)

/** One-off messages of the detail page. */
sealed interface DetailEvent {
    data object LoginRequired : DetailEvent
    data class Favorite(val added: Boolean) : DetailEvent
    data object Liked : DetailEvent
    data class Failed(val message: String) : DetailEvent
}

/** Loads one album and handles its favorite and like actions. */
class DetailViewModel(
    private val comics: ComicSource,
    private val accountSource: AccountSource,
    private val account: AccountRepository,
    history: ReadingHistoryRepository,
    private val albumId: String,
    private val taste: TasteRepository? = null,
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
) : ViewModel() {
    private val state = MutableStateFlow(DetailUiState())
    private val events = Channel<DetailEvent>(Channel.BUFFERED)
    private var openedAt = 0L
    private var engaged = false
    private var collectedOnce = false

    val uiState: StateFlow<DetailUiState> = state.asStateFlow()

    /** Reading position of this album on this device. */
    val progress: StateFlow<ReadingRecord?> = history.records
        .map { records -> records.firstOrNull { it.albumId == albumId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, history.progress(albumId))

    val messages: Flow<DetailEvent> = events.receiveAsFlow()

    init {
        load()
    }

    /** Records adding the album to the shelf or the download queue. */
    fun collected() {
        engaged = true
        if (collectedOnce) return
        collectedOnce = true
        taste?.record(albumId, TasteSignal.Collect)
    }

    /** Leaving within [BounceMillis] of loading without any action counts against the album. */
    override fun onCleared() {
        if (openedAt > 0 && !engaged && clock() - openedAt < BounceMillis) taste?.record(albumId, TasteSignal.Bounce)
    }

    fun retry() {
        state.value = DetailUiState()
        load()
    }

    fun toggleFavorite() {
        val current = state.value
        if (current.favoriteBusy) return
        if (account.account.value == null) {
            events.trySend(DetailEvent.LoginRequired)
            return
        }
        state.update { it.copy(favoriteBusy = true) }
        viewModelScope.launch {
            when (val outcome = accountSource.toggleFavorite(albumId, current.favorite)) {
                is Outcome.Ok -> {
                    state.update { it.copy(favorite = outcome.value, favoriteBusy = false) }
                    engaged = true
                    if (outcome.value) taste?.record(albumId, TasteSignal.Favorite)
                    account.update { user ->
                        val count = user.favoriteCount ?: return@update user
                        user.copy(favoriteCount = (count + if (outcome.value) 1 else -1).coerceAtLeast(0))
                    }
                    events.trySend(DetailEvent.Favorite(outcome.value))
                }
                is Outcome.Err -> {
                    state.update { it.copy(favoriteBusy = false) }
                    events.trySend(DetailEvent.Failed(outcome.message))
                }
            }
        }
    }

    fun like() {
        val current = state.value
        if (current.likeBusy || current.liked) return
        if (account.account.value == null) {
            events.trySend(DetailEvent.LoginRequired)
            return
        }
        state.update { it.copy(likeBusy = true) }
        viewModelScope.launch {
            when (val outcome = accountSource.like(albumId)) {
                is Outcome.Ok -> {
                    state.update { it.copy(liked = true, likeBusy = false) }
                    engaged = true
                    taste?.record(albumId, TasteSignal.Like)
                    events.trySend(DetailEvent.Liked)
                }
                is Outcome.Err -> {
                    state.update { it.copy(likeBusy = false) }
                    events.trySend(DetailEvent.Failed(outcome.message))
                }
            }
        }
    }

    private fun load() {
        viewModelScope.launch {
            state.value = when (val outcome = comics.detail(albumId)) {
                is Outcome.Ok -> {
                    val detail = outcome.value
                    taste?.opened(
                        albumId = albumId,
                        title = detail.title,
                        features = AlbumFeatures(detail.tags, detail.authors, TitleKeywords.of(detail.title)),
                        related = detail.related,
                    )
                    openedAt = clock()
                    DetailUiState(
                        detail = detail,
                        loading = false,
                        favorite = detail.favorite,
                        liked = detail.liked,
                    )
                }
                is Outcome.Err -> DetailUiState(loading = false, error = outcome.message)
            }
        }
    }
}

private const val BounceMillis = 4_000L
