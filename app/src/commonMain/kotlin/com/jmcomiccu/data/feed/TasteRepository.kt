package com.jmcomiccu.data.feed

import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.data.ReadingRecord
import com.jmcomiccu.data.TextStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** Stored taste profile and the signals that change it. */
class TasteRepository(
    private val store: TextStore,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.Default,
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
    private val saveDelayMillis: Long = 0L,
) {
    private val mutable = MutableStateFlow(read())
    private var saveJob: Job? = null

    /** Current profile. */
    val state: StateFlow<TasteState> = mutable.asStateFlow()

    /** Records [signal] on an album; pass [features] when the details are known. */
    fun record(albumId: String, signal: TasteSignal, features: AlbumFeatures? = null) =
        change { TasteModel.record(it, albumId, features, signal, clock()) }

    /** Records an opened album with its details and related albums. */
    fun opened(albumId: String, title: String, features: AlbumFeatures, related: List<ComicCard>) = change {
        val now = clock()
        val withSeed = TasteModel.related(it, albumId, title, related, now)
        TasteModel.record(withSeed, albumId, features, TasteSignal.Open, now)
    }

    /** Adds [weight] of reading engagement to an album. */
    fun engaged(albumId: String, weight: Double) =
        change { TasteModel.reward(it, albumId, null, weight, clock(), opens = true) }

    /** Records a search for [query] as an interest. */
    fun searched(query: String) {
        val text = query.trim()
        if (text.length < 2 || text.removePrefix("JM").removePrefix("jm").all { it.isDigit() }) return
        change { TasteModel.reward(it, "search:$text", AlbumFeatures(tags = listOf(text)), TasteSignal.Search.weight, clock()) }
    }

    /** Counts shows of [cards] from [channelKey]. */
    fun showed(cards: List<ComicCard>, channelKey: String) = change { TasteModel.showed(it, cards, channelKey, clock()) }

    /** Lowers what [cards] share with the profile after they scrolled past unopened. */
    fun skipped(cards: List<ComicCard>) = change { TasteModel.skipped(it, cards, clock()) }

    /** Counts a click on an item of [channelKey]. */
    fun clicked(channelKey: String) = change { TasteModel.clicked(it, channelKey, clock()) }

    /** Marks an album as not interesting. */
    fun disliked(albumId: String, channelKey: String, card: ComicCard? = null) =
        change { TasteModel.disliked(it, albumId, channelKey, clock(), card) }

    /** Blocks a key such as `a:author` or `t:tag`. */
    fun mute(key: String) = change { TasteModel.mute(it, key, clock()) }

    /** Removes the block of [key]. */
    fun unmute(key: String) = change { TasteModel.unmute(it, key) }

    /** Removes one learned interest, such as `t:tag` or `a:author`. */
    fun forget(key: String) = change { it.copy(weights = it.weights - key, recent = it.recent - key) }

    /** Seeds an empty profile once from [records] of the reading history. */
    fun bootstrap(records: List<ReadingRecord>) {
        if (mutable.value.bootstrapped) return
        change { state ->
            if (state.bootstrapped) return@change state
            val now = clock()
            var next = state
            records.take(BootstrapLimit).forEachIndexed { index, record ->
                val features = AlbumFeatures(
                    authors = listOfNotNull(record.author.takeIf { it.isNotBlank() }),
                    keywords = TitleKeywords.of(record.title),
                )
                val weight = BootstrapWeight * (1.0 - index.toDouble() / (BootstrapLimit * 2))
                next = TasteModel.reward(next, record.albumId, features, weight, now, opens = true)
            }
            next.copy(bootstrapped = true, recent = emptyMap())
        }
    }

    /** Replaces the whole profile with [restored]. */
    fun restore(restored: TasteState) = change { restored }

    /** Clears the whole profile. */
    fun reset() = change { TasteState(bootstrapped = true) }

    /** Strongest interests with their current weights; tags use `t:`, authors `a:`. */
    fun interests(prefix: String, count: Int): List<Pair<String, Double>> = TasteModel.top(state.value, prefix, clock(), count)

    private fun change(transform: (TasteState) -> TasteState) {
        mutable.update(transform)
        if (saveDelayMillis <= 0L) {
            val snapshot = mutable.value
            scope.launch(io) { write(snapshot) }
            return
        }
        if (saveJob?.isActive == true) return
        saveJob = scope.launch(io) {
            delay(saveDelayMillis)
            write(mutable.value)
        }
    }

    private fun write(snapshot: TasteState) {
        store.write(JsonFormat.encodeToString(TasteState.serializer(), snapshot))
    }

    private fun read(): TasteState =
        store.read()?.let { runCatching { JsonFormat.decodeFromString(TasteState.serializer(), it) }.getOrNull() } ?: TasteState()

    private companion object {
        val JsonFormat = Json { ignoreUnknownKeys = true }
        const val BootstrapLimit = 30
        const val BootstrapWeight = 0.8
    }
}
