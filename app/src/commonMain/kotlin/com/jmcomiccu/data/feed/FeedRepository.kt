package com.jmcomiccu.data.feed

import androidx.compose.runtime.Immutable
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.ExploreSource
import com.jmcomiccu.comic.Outcome
import io.kazusa.jmcomic.core.protocol.JmxMagicConstants
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** One feed card with the channel it came from. */
@Immutable
data class FeedItem(val card: ComicCard, val channel: FeedChannel)

/** Card waiting in a channel buffer; [hint] is its position score in the source list, 1 for the first. */
private class Pending(val card: ComicCard, val hint: Double)

/** Builds feed batches from several channels and ranks every card against the taste profile. */
class FeedRepository(
    private val comics: ComicSource,
    private val explore: ExploreSource,
    private val taste: TasteRepository,
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
    private val random: Random = Random.Default,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private val lock = Mutex()
    private val buffers = mutableMapOf<String, ArrayDeque<Pending>>()
    private val nextPages = mutableMapOf<String, Int>()
    private val exhausted = mutableSetOf<String>()
    private val served = mutableSetOf<String>()
    private var hotTags: List<String>? = null

    /** Starts a new feed: buffers and the served set are cleared. */
    suspend fun restart() = lock.withLock {
        buffers.clear()
        nextPages.clear()
        exhausted.clear()
        served.clear()
    }

    /** Puts unshown [items] back into their buffers for the next batches. */
    suspend fun requeue(items: List<FeedItem>) = lock.withLock {
        items.asReversed().forEach { item ->
            if (served.remove(item.card.id)) buffers.getOrPut(item.channel.key) { ArrayDeque() }.addFirst(Pending(item.card, 1.0))
        }
    }

    /** Next [size] items, best first with neighbors varied; fails only when no channel returns anything. */
    suspend fun next(size: Int): Outcome<List<FeedItem>> = withContext(worker) {
        lock.withLock {
            val tags = hotTags ?: (explore.hotTags() as? Outcome.Ok)?.value?.also { hotTags = it }.orEmpty()
            val now = clock()
            val state = taste.state.value
            val candidates = TasteModel.candidates(state, tags, now).filterNot { it.channel.key in exhausted }
            val plan = TasteModel.plan(state, candidates, size, now, random)
            warmUp(plan)
            val scorer = Scorer(taste.state.value, now)
            val items = mutableListOf<Scored>()
            var lastError: String? = null
            for (channel in plan) {
                val picked = take(channel, scorer) { lastError = it } ?: fallback(scorer) { lastError = it }
                if (picked != null) items += picked
            }
            if (items.isEmpty() && lastError != null) Outcome.Err(lastError.orEmpty()) else Outcome.Ok(arrange(items))
        }
    }

    private suspend fun fallback(scorer: Scorer, onError: (String) -> Unit): Scored? {
        for (channel in listOf(FeedChannel.Random, FeedChannel.Latest, FeedChannel.Weekly)) {
            if (channel.key in exhausted) continue
            take(channel, scorer, onError)?.let { return it }
        }
        return null
    }

    /** Takes the best fresh card of [channel], loading its next page when the buffer runs dry. */
    private suspend fun take(channel: FeedChannel, scorer: Scorer, onError: (String) -> Unit): Scored? {
        repeat(MaxPagesPerTake) {
            val buffer = buffers.getOrPut(channel.key) { ArrayDeque() }
            buffer.removeAll { it.card.id in served || scorer.rejects(it.card) }
            val best = buffer.maxByOrNull { scorer.score(it) }
            if (best != null) {
                buffer.remove(best)
                served += best.card.id
                return Scored(FeedItem(best.card, channel), scorer.score(best) + scorer.channelBonus(channel))
            }
            if (channel.key in exhausted) return null
            when (val outcome = load(channel)) {
                is Outcome.Err -> {
                    onError(outcome.message)
                    exhausted += channel.key
                    return null
                }
                is Outcome.Ok -> {
                    if (outcome.value.isEmpty()) {
                        exhausted += channel.key
                        return null
                    }
                    buffer.addAll(pending(outcome.value))
                }
            }
        }
        return null
    }

    /** Loads the first page of every planned channel with an empty buffer at the same time. */
    private suspend fun warmUp(plan: List<FeedChannel>) {
        val jobs = plan.distinctBy { it.key }
            .filter { it.key !in exhausted && buffers[it.key].isNullOrEmpty() }
            .mapNotNull { channel -> reserve(channel)?.let { channel to it } }
        if (jobs.size < 2) {
            jobs.forEach { (channel, page) -> nextPages[channel.key] = page }
            return
        }
        val results = coroutineScope { jobs.map { (channel, page) -> async { fetch(channel, page) } }.awaitAll() }
        jobs.zip(results).forEach { (job, outcome) ->
            val (channel, page) = job
            when (outcome) {
                is Outcome.Err -> nextPages[channel.key] = page
                is Outcome.Ok -> if (outcome.value.isEmpty()) {
                    exhausted += channel.key
                } else {
                    buffers.getOrPut(channel.key) { ArrayDeque() }.addAll(pending(outcome.value))
                }
            }
        }
    }

    private fun pending(cards: List<ComicCard>): List<Pending> {
        val last = (cards.size - 1).coerceAtLeast(1).toDouble()
        return cards.mapIndexed { index, card -> Pending(card, 1.0 - index / last) }
    }

    private fun reserve(channel: FeedChannel): Int? {
        val page = nextPages[channel.key] ?: 1
        if (page > MaxPages) return null
        nextPages[channel.key] = page + 1
        return page
    }

    private suspend fun load(channel: FeedChannel): Outcome<List<ComicCard>> {
        val page = reserve(channel) ?: return Outcome.Ok(emptyList())
        return fetch(channel, page)
    }

    private suspend fun fetch(channel: FeedChannel, page: Int): Outcome<List<ComicCard>> {
        val outcome = when (channel) {
            is FeedChannel.Tag -> comics.search(channel.tag, if (page % 2 == 1) JmxMagicConstants.ORDER_BY_VIEW else JmxMagicConstants.ORDER_BY_LATEST, (page + 1) / 2)
            is FeedChannel.Author -> comics.search(channel.author, JmxMagicConstants.ORDER_BY_LATEST, page)
            is FeedChannel.Hot -> comics.search(channel.tag, JmxMagicConstants.ORDER_BY_VIEW, page)
            is FeedChannel.Related -> return Outcome.Ok(if (page == 1) relatedCards(channel.albumId) else emptyList())
            FeedChannel.Latest -> explore.latest(page)
            FeedChannel.Weekly -> comics.browse(JmxMagicConstants.CATEGORY_ALL, JmxMagicConstants.ORDER_BY_VIEW, JmxMagicConstants.TIME_WEEK, page)
            FeedChannel.Random -> explore.randomRecommend()
        }
        return when (outcome) {
            is Outcome.Ok -> Outcome.Ok(outcome.value.comics)
            is Outcome.Err -> outcome
        }
    }

    private fun relatedCards(albumId: String): List<ComicCard> =
        taste.state.value.seeds.firstOrNull { it.albumId == albumId }?.cards.orEmpty()
            .map { ComicCard(it.id, it.title, it.author, it.cover) }

    /**
     * Orders [items] best first while keeping each screen of [ScreenSize] varied:
     * repeated channels and authors on one screen lower a card's place.
     */
    private fun arrange(items: List<Scored>): List<FeedItem> {
        val left = items.sortedByDescending { it.score }.toMutableList()
        val result = mutableListOf<FeedItem>()
        while (left.isNotEmpty()) {
            val screen = result.takeLast(result.size % ScreenSize)
            val previous = result.lastOrNull()
            val index = left.indices.maxBy { i ->
                val item = left[i].item
                var value = left[i].score
                if (previous != null && item.channel.key == previous.channel.key) value -= 0.35
                if (screen.any { it.channel.statKey == item.channel.statKey }) value -= 0.15
                if (item.card.author.isNotBlank() && screen.any { it.card.author == item.card.author }) value -= 0.5
                value
            }
            result += left.removeAt(index).item
        }
        return result
    }

    private class Scored(val item: FeedItem, val score: Double)

    /** Card scores for one batch against a fixed profile snapshot. */
    private inner class Scorer(private val state: TasteState, private val now: Long) {
        private val tags = TasteModel.topBlended(state, TasteModel.TagPrefix, now, 15)
        private val noise = mutableMapOf<String, Double>()
        private val cache = mutableMapOf<String, Double>()

        fun rejects(card: ComicCard): Boolean = TasteModel.excluded(state, card.id, now) || TasteModel.blocked(state, card)

        fun score(pending: Pending): Double = cache.getOrPut(pending.card.id) {
            val affinity = TasteModel.affinity(state, pending.card, now, tags)
            TasteModel.squash(affinity) + pending.hint * HintWeight + noise.getOrPut(pending.card.id) { random.nextDouble() * NoiseWeight }
        }

        fun channelBonus(channel: FeedChannel): Double = TasteModel.clickRate(state, channel, now) * ChannelWeight
    }

    private companion object {
        const val MaxPages = 20
        const val MaxPagesPerTake = 3
        const val ScreenSize = 4
        const val HintWeight = 0.12
        const val NoiseWeight = 0.22
        const val ChannelWeight = 0.8
    }
}
