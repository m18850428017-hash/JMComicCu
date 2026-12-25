package com.jmcomiccu.data.feed

import com.jmcomiccu.platform.platformSync

import com.jmcomiccu.comic.ComicCard
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

/** Weight that halves every [TasteModel.WeightHalfLifeMillis]. */
@Serializable
data class Weighted(val value: Double, val at: Long)

/** Shows and clicks of one feed channel, halving every [TasteModel.ChannelHalfLifeMillis]. */
@Serializable
data class ChannelStat(val shows: Double = 0.0, val clicks: Double = 0.0, val at: Long = 0)

/** Tags, authors and title keywords of an album. */
@Serializable
data class AlbumFeatures(
    val tags: List<String> = emptyList(),
    val authors: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
)

/** Album card kept for the related channel. */
@Serializable
data class SeedCard(val id: String, val title: String, val author: String = "", val cover: String = "")

/** Album the user engaged with and the albums the server lists as related to it. */
@Serializable
data class Seed(val albumId: String, val title: String, val cards: List<SeedCard>, val strength: Weighted)

/** Local taste profile; nothing of it leaves the device. */
@Serializable
data class TasteState(
    val weights: Map<String, Weighted> = emptyMap(),
    /** Session interests, halving every [TasteModel.RecentHalfLifeMillis]. */
    val recent: Map<String, Weighted> = emptyMap(),
    val channels: Map<String, ChannelStat> = emptyMap(),
    val features: Map<String, AlbumFeatures> = emptyMap(),
    val seen: Map<String, Long> = emptyMap(),
    val opened: List<String> = emptyList(),
    val hidden: List<String> = emptyList(),
    /** Blocked `t:`, `a:` and `w:` keys. */
    val muted: List<String> = emptyList(),
    val seeds: List<Seed> = emptyList(),
    /** Number of shown cards whose title contains a keyword. */
    val keywordCounts: Map<String, Int> = emptyMap(),
    /** Number of shown cards counted in [keywordCounts]. */
    val shownTitles: Int = 0,
    /** True once the reading history has been imported. */
    val bootstrapped: Boolean = false,
)

/** User actions that teach the profile, with their weights. */
enum class TasteSignal(val weight: Double, val opens: Boolean) {
    Open(1.0, true),
    Read(2.0, true),
    Like(2.5, false),
    Favorite(4.0, false),
    Collect(3.0, false),
    Search(1.5, false),
    Bounce(-0.8, false),
    Dislike(-3.0, false),
}

/** Source of feed candidates. */
sealed interface FeedChannel {
    val key: String

    /** Key of the click statistics; channels of one kind may share it. */
    val statKey: String get() = key

    data class Tag(val tag: String) : FeedChannel {
        override val key: String get() = "tag:$tag"
    }

    data class Author(val author: String) : FeedChannel {
        override val key: String get() = "author:$author"
    }

    data class Hot(val tag: String) : FeedChannel {
        override val key: String get() = "hot:$tag"
    }

    /** Albums related to [albumId], titled [title]. */
    data class Related(val albumId: String, val title: String) : FeedChannel {
        override val key: String get() = "related:$albumId"
        override val statKey: String get() = "related"
    }

    data object Latest : FeedChannel {
        override val key: String get() = "latest"
    }

    data object Weekly : FeedChannel {
        override val key: String get() = "rank:week"
    }

    data object Random : FeedChannel {
        override val key: String get() = "random"
    }
}

/** Channel with the prior it starts from before click feedback. */
data class ChannelCandidate(val channel: FeedChannel, val prior: Double)

/** Pure update, scoring and planning rules of the taste profile. */
object TasteModel {
    const val WeightHalfLifeMillis = 14L * 24 * 60 * 60 * 1000
    const val RecentHalfLifeMillis = 45L * 60 * 1000
    const val ChannelHalfLifeMillis = 7L * 24 * 60 * 60 * 1000
    const val SeedHalfLifeMillis = 2L * 24 * 60 * 60 * 1000
    const val SeenWindowMillis = 3L * 24 * 60 * 60 * 1000
    const val TagPrefix = "t:"
    const val AuthorPrefix = "a:"
    const val KeywordPrefix = "w:"
    private const val FeatureLimit = 400
    private const val SeenLimit = 2_000
    private const val OpenedLimit = 600
    private const val HiddenLimit = 600
    private const val RecentLimit = 120
    private const val KeywordCountLimit = 3_000
    private const val SeedLimit = 12
    private const val SeedCardLimit = 16
    private const val TopTags = 5
    private const val TopAuthors = 2
    private const val TopSeeds = 3
    private const val HotChannels = 3
    private const val RecentBoost = 1.5
    private const val KeywordShare = 0.6
    private const val SkipWeight = -0.12
    private const val MuteWeight = -6.0

    /** [weight] decayed to the time [now]. */
    fun decayed(weight: Weighted, now: Long): Double = weight.value * halfLife(now - weight.at, WeightHalfLifeMillis)

    private fun recentDecayed(weight: Weighted, now: Long): Double = weight.value * halfLife(now - weight.at, RecentHalfLifeMillis)

    private fun halfLife(elapsed: Long, halfLife: Long): Double = 0.5.pow(elapsed.coerceAtLeast(0).toDouble() / halfLife)

    private fun ChannelStat.decayedTo(now: Long): ChannelStat {
        val factor = halfLife(now - at, ChannelHalfLifeMillis)
        return ChannelStat(shows * factor, clicks * factor, now)
    }

    /** Long-term plus session weight of [key]. */
    fun blended(state: TasteState, key: String, now: Long): Double =
        (state.weights[key]?.let { decayed(it, now) } ?: 0.0) +
            RecentBoost * (state.recent[key]?.let { recentDecayed(it, now) } ?: 0.0)

    /** Applies [signal] on [albumId]; [features] are remembered for later signals without details. */
    fun record(state: TasteState, albumId: String, features: AlbumFeatures?, signal: TasteSignal, now: Long): TasteState =
        reward(state, albumId, features, signal.weight, now, opens = signal.opens, hides = signal == TasteSignal.Dislike)

    /** Adds [weight] to the tags, authors and keywords of [albumId]. */
    fun reward(
        state: TasteState,
        albumId: String,
        features: AlbumFeatures?,
        weight: Double,
        now: Long,
        opens: Boolean = false,
        hides: Boolean = false,
    ): TasteState {
        val known = features ?: state.features[albumId] ?: AlbumFeatures()
        val main = (known.tags.map { TagPrefix + it.trim() } + known.authors.map { AuthorPrefix + it.trim() })
            .filter { it.length > 2 }.distinct()
        val words = known.keywords.map { KeywordPrefix + it }.filter { it.length > 3 }.distinct()
        val changes = mutableMapOf<String, Double>()
        if (main.isNotEmpty()) main.forEach { changes[it] = weight / sqrt(main.size.toDouble()) }
        if (words.isNotEmpty()) words.forEach { changes[it] = (changes[it] ?: 0.0) + weight * KeywordShare / sqrt(words.size.toDouble()) }
        val cached = if (features != null) (state.features - albumId + (albumId to features)).trimTo(FeatureLimit) else state.features
        val opened = if (opens) (state.opened - albumId + albumId).takeLast(OpenedLimit) else state.opened
        val hidden = if (hides) (state.hidden - albumId + albumId).takeLast(HiddenLimit) else state.hidden
        val seeds = state.seeds.map { seed ->
            if (seed.albumId != albumId) seed else seed.copy(strength = Weighted(seedStrength(seed, now) + weight, now))
        }
        return state.copy(
            weights = state.weights.plusWeights(changes, now, ::decayed),
            recent = state.recent.plusWeights(changes, now, ::recentDecayed).strongest(RecentLimit, now),
            features = cached,
            opened = opened,
            hidden = hidden,
            seeds = seeds,
        )
    }

    /** Lowers keys the profile already has for cards that scrolled past without a click. */
    fun skipped(state: TasteState, cards: List<ComicCard>, now: Long): TasteState {
        if (cards.isEmpty()) return state
        val changes = mutableMapOf<String, Double>()
        cards.forEach { card ->
            val keys = cardKeys(state, card).filter { (state.weights[it]?.value ?: 0.0) > 0.0 }
            keys.forEach { changes[it] = (changes[it] ?: 0.0) + SkipWeight / sqrt(keys.size.toDouble()) }
        }
        if (changes.isEmpty()) return state
        return state.copy(
            weights = state.weights.plusWeights(changes, now, ::decayed),
            recent = state.recent.plusWeights(changes.filterKeys { it in state.recent }, now, ::recentDecayed),
        )
    }

    /** Remembers the related albums of [albumId] for the related channel. */
    fun related(state: TasteState, albumId: String, title: String, cards: List<ComicCard>, now: Long): TasteState {
        val list = cards.filter { it.id != albumId }.take(SeedCardLimit).map { SeedCard(it.id, it.title, it.author, it.coverUrl) }
        if (list.isEmpty()) return state
        val old = state.seeds.firstOrNull { it.albumId == albumId }
        val seed = Seed(albumId, title, list, old?.strength ?: Weighted(0.0, now))
        val seeds = (state.seeds.filterNot { it.albumId == albumId } + seed)
            .sortedByDescending { seedStrength(it, now) }
            .take(SeedLimit)
        return state.copy(seeds = seeds)
    }

    /** Counts a show of [cards] from [channelKey] and the keywords of their titles. */
    fun showed(state: TasteState, cards: List<ComicCard>, channelKey: String, now: Long): TasteState {
        val ids = cards.map { it.id }
        val stat = (state.channels[channelKey] ?: ChannelStat(at = now)).decayedTo(now)
        val seen = ((state.seen - ids.toSet()) + ids.associateWith { now }).trimTo(SeenLimit)
        val counts = state.keywordCounts.toMutableMap()
        cards.forEach { card -> TitleKeywords.of(card.title).forEach { counts[it] = (counts[it] ?: 0) + 1 } }
        return state.copy(
            channels = state.channels + (channelKey to stat.copy(shows = stat.shows + ids.size)),
            seen = seen,
            keywordCounts = counts.trimTo(KeywordCountLimit),
            shownTitles = state.shownTitles + cards.size,
        )
    }

    /** Counts a click on an item of [channelKey]. */
    fun clicked(state: TasteState, channelKey: String, now: Long): TasteState {
        val stat = (state.channels[channelKey] ?: ChannelStat(at = now)).decayedTo(now)
        return state.copy(channels = state.channels + (channelKey to stat.copy(clicks = stat.clicks + 1, shows = maxOf(stat.shows, stat.clicks + 1))))
    }

    /** Marks [albumId] as not interesting and lowers [channelKey]; [card] adds its author and keywords. */
    fun disliked(state: TasteState, albumId: String, channelKey: String, now: Long, card: ComicCard? = null): TasteState {
        val stat = (state.channels[channelKey] ?: ChannelStat(at = now)).decayedTo(now)
        val lowered = state.copy(channels = state.channels + (channelKey to stat.copy(shows = stat.shows + 3)))
        val tag = channelKey.removePrefix("tag:").takeIf { channelKey.startsWith("tag:") }
        val features = state.features[albumId]
            ?: AlbumFeatures(
                tags = listOfNotNull(tag),
                authors = listOfNotNull(card?.author?.takeIf { it.isNotBlank() }),
                keywords = card?.let { TitleKeywords.of(it.title) }.orEmpty(),
            )
        return record(lowered, albumId, features, TasteSignal.Dislike, now)
    }

    /** Blocks [key], such as `a:author` or `t:tag`, until it is unblocked. */
    fun mute(state: TasteState, key: String, now: Long): TasteState = state.copy(
        muted = (state.muted - key + key),
        weights = state.weights + (key to Weighted(MuteWeight, now)),
        recent = state.recent - key,
    )

    /** Removes the block of [key]. */
    fun unmute(state: TasteState, key: String): TasteState = state.copy(muted = state.muted - key, weights = state.weights - key)

    /** Positive long-term weights of [prefix] keys, strongest first. */
    fun top(state: TasteState, prefix: String, now: Long, count: Int): List<Pair<String, Double>> =
        state.weights.asSequence()
            .filter { it.key.startsWith(prefix) && it.key !in state.muted }
            .map { it.key.removePrefix(prefix) to decayed(it.value, now) }
            .filter { it.second > 0.05 }
            .sortedByDescending { it.second }
            .take(count)
            .toList()

    /** Positive long-term plus session weights of [prefix] keys, strongest first. */
    fun topBlended(state: TasteState, prefix: String, now: Long, count: Int): List<Pair<String, Double>> =
        (state.weights.keys + state.recent.keys).asSequence()
            .filter { it.startsWith(prefix) && it !in state.muted }
            .distinct()
            .map { it.removePrefix(prefix) to blended(state, it, now) }
            .filter { it.second > 0.05 }
            .sortedByDescending { it.second }
            .take(count)
            .toList()

    /** True when [albumId] must not be shown again yet. */
    fun excluded(state: TasteState, albumId: String, now: Long): Boolean =
        albumId in state.hidden || albumId in state.opened || (state.seen[albumId]?.let { now - it < SeenWindowMillis } == true)

    /** True when [card] has a blocked author, tag or keyword. */
    fun blocked(state: TasteState, card: ComicCard): Boolean {
        if (state.muted.isEmpty()) return false
        val keys = cardKeys(state, card)
        if (keys.any { it in state.muted }) return true
        return state.muted.any { key ->
            val word = key.substringAfter(':')
            word.length >= 2 && (key.startsWith(TagPrefix) || key.startsWith(KeywordPrefix)) && card.title.contains(word, ignoreCase = true)
        }
    }

    /** Profile keys of [card]: its author, title keywords and cached tags. */
    fun cardKeys(state: TasteState, card: ComicCard): List<String> {
        val keys = mutableListOf<String>()
        if (card.author.isNotBlank()) keys += AuthorPrefix + card.author.trim()
        TitleKeywords.of(card.title).forEach { keys += KeywordPrefix + it }
        state.features[card.id]?.tags?.forEach { keys += TagPrefix + it.trim() }
        return keys.distinct()
    }

    /** Affinity of [card] by its author, title keywords, tags found in the title and cached tags. */
    fun affinity(state: TasteState, card: ComicCard, now: Long, tags: List<Pair<String, Double>> = topBlended(state, TagPrefix, now, 15)): Double {
        var score = 0.0
        if (card.author.isNotBlank()) score += blended(state, AuthorPrefix + card.author.trim(), now)
        tags.forEach { (tag, weight) ->
            if (tag.length >= 2 && card.title.contains(tag, ignoreCase = true)) score += weight * 0.5
        }
        TitleKeywords.of(card.title).forEach { word ->
            score += blended(state, KeywordPrefix + word, now) * rarity(state, word) * 0.8
        }
        state.features[card.id]?.tags?.takeIf { it.isNotEmpty() }?.let { cached ->
            score += cached.sumOf { blended(state, TagPrefix + it.trim(), now) } / sqrt(cached.size.toDouble())
        }
        return score
    }

    /** Weight factor of [word]: near 1 for rare keywords, small for keywords in most titles. */
    internal fun rarity(state: TasteState, word: String): Double {
        val count = state.keywordCounts[word] ?: 0
        return (ln((state.shownTitles + 20.0) / (count + 1.0)) / ln(20.0)).coerceIn(0.2, 1.5)
    }

    /** Decayed engagement of [seed]. */
    fun seedStrength(seed: Seed, now: Long): Double = seed.strength.value * halfLife(now - seed.strength.at, SeedHalfLifeMillis)

    /** Channels to draw from with their priors; [hotTags] fill in while the profile is thin. */
    fun candidates(state: TasteState, hotTags: List<String>, now: Long): List<ChannelCandidate> {
        val tags = topBlended(state, TagPrefix, now, TopTags)
        val authors = topBlended(state, AuthorPrefix, now, TopAuthors)
        val strongest = (tags + authors).maxOfOrNull { it.second } ?: 0.0
        val learned = tags.map { ChannelCandidate(FeedChannel.Tag(it.first), 0.55 + 0.45 * it.second / strongest) } +
            authors.map { ChannelCandidate(FeedChannel.Author(it.first), 0.45 + 0.35 * it.second / strongest) }
        val seeds = state.seeds
            .map { it to seedStrength(it, now) }
            .filter { it.second > 0.5 && it.first.cards.isNotEmpty() }
            .sortedByDescending { it.second }
            .take(TopSeeds)
        val seedTop = seeds.maxOfOrNull { it.second } ?: 1.0
        val related = seeds.map { (seed, strength) ->
            ChannelCandidate(FeedChannel.Related(seed.albumId, TitleKeywords.plain(seed.title)), 0.5 + 0.35 * strength / seedTop)
        }
        val warm = learned.isNotEmpty() || related.isNotEmpty()
        val known = tags.map { it.first }.toSet()
        val hot = hotTags
            .filterNot { it in known || TagPrefix + it in state.muted }
            .take(HotChannels)
            .map { ChannelCandidate(FeedChannel.Hot(it), if (warm) 0.18 else 0.4) }
        val general = listOf(
            ChannelCandidate(FeedChannel.Weekly, if (warm) 0.35 else 0.5),
            ChannelCandidate(FeedChannel.Latest, if (warm) 0.3 else 0.45),
            ChannelCandidate(FeedChannel.Random, 0.25),
        )
        return learned + related + hot + general
    }

    /** Sampled click rate of [channel]. */
    fun sampledClickRate(state: TasteState, channel: FeedChannel, now: Long, random: Random): Double {
        val stat = (state.channels[channel.statKey] ?: ChannelStat(at = now)).decayedTo(now)
        return sampleBeta(stat.clicks + 1.0, (stat.shows - stat.clicks).coerceAtLeast(0.0) + 3.0, random)
    }

    /** Mean click rate of [channel]. */
    fun clickRate(state: TasteState, channel: FeedChannel, now: Long): Double {
        val stat = (state.channels[channel.statKey] ?: ChannelStat(at = now)).decayedTo(now)
        return (stat.clicks + 1.0) / (stat.shows.coerceAtLeast(stat.clicks) + 4.0)
    }

    /** Picks a channel for each of [slots] by sampling click rates and spreading picks across channels. */
    fun plan(state: TasteState, candidates: List<ChannelCandidate>, slots: Int, now: Long, random: Random): List<FeedChannel> {
        if (candidates.isEmpty()) return emptyList()
        val picks = mutableMapOf<String, Int>()
        return List(slots) {
            val best = candidates.maxBy { candidate ->
                val clickRate = sampledClickRate(state, candidate.channel, now, random)
                candidate.prior * (0.5 + clickRate * 2.0) / (1.0 + 0.8 * (picks[candidate.channel.key] ?: 0))
            }
            picks[best.channel.key] = (picks[best.channel.key] ?: 0) + 1
            best.channel
        }
    }

    /** Beta draw from two gamma draws. */
    internal fun sampleBeta(alpha: Double, beta: Double, random: Random): Double {
        val x = sampleGamma(alpha, random)
        val y = sampleGamma(beta, random)
        return if (x + y == 0.0) 0.5 else x / (x + y)
    }

    /** Gamma draw for shape at least one. */
    private fun sampleGamma(shape: Double, random: Random): Double {
        val d = shape - 1.0 / 3.0
        val c = 1.0 / sqrt(9.0 * d)
        while (true) {
            var x: Double
            var v: Double
            do {
                x = normal(random)
                v = 1.0 + c * x
            } while (v <= 0)
            v = v * v * v
            val u = random.nextDouble()
            if (u < 1 - 0.0331 * x * x * x * x) return d * v
            if (ln(u) < 0.5 * x * x + d * (1 - v + ln(v))) return d * v
        }
    }

    private fun normal(random: Random): Double {
        val u1 = random.nextDouble().coerceAtLeast(1e-12)
        val u2 = random.nextDouble()
        return sqrt(-2.0 * ln(u1)) * kotlin.math.cos(2 * Math.PI * u2)
    }

    private fun Map<String, Weighted>.plusWeights(
        changes: Map<String, Double>,
        now: Long,
        decay: (Weighted, Long) -> Double,
    ): Map<String, Weighted> {
        if (changes.isEmpty()) return this
        val result = toMutableMap()
        changes.forEach { (key, delta) ->
            val current = result[key]?.let { decay(it, now) } ?: 0.0
            result[key] = Weighted(current + delta, now)
        }
        return result.filterValues { abs(it.value) > 0.01 }
    }

    private fun Map<String, Weighted>.strongest(limit: Int, now: Long): Map<String, Weighted> =
        if (size <= limit) this else entries.sortedByDescending { abs(recentDecayed(it.value, now)) }.take(limit).associate { it.key to it.value }

    private fun <K, V> Map<K, V>.trimTo(limit: Int): Map<K, V> =
        if (size <= limit) this else entries.drop(size - limit).associate { it.key to it.value }

    /** Logistic squash used to blend affinity into ranking. */
    internal fun squash(value: Double): Double = 1.0 / (1.0 + exp(-value))
}

/** Keywords of an album title: circle, artist, group and series names in brackets. */
object TitleKeywords {
    private val Bracket = Regex("""\[([^\[\]]+)]|【([^【】]+)】|\(([^()]+)\)|（([^（）]+)）""")
    private val Whitespace = Regex("""\s+""")
    private val Separators = Regex("""[()（）|｜/／、,，&＆]+|\s+[x×]\s+""")
    private const val MaxKeywords = 8
    private const val CacheLimit = 4_000
    private val cache = object : LinkedHashMap<String, List<String>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?): Boolean = size > CacheLimit
    }

    /** [title] without bracketed parts and alternate titles after a bar. */
    fun plain(title: String): String =
        title.replace(Bracket, " ").substringBefore("|").substringBefore("｜").replace(Whitespace, " ").trim().ifEmpty { title }

    /** Lowercase keywords of [title], at most eight. */
    fun of(title: String): List<String> {
        platformSync(cache) { cache[title]?.let { return it } }
        val words = linkedSetOf<String>()
        Bracket.findAll(title).forEach { match ->
            val inside = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty()
            inside.split(Separators).forEach { part ->
                val word = part.trim().lowercase()
                if (word.length in 2..30 && !word.all { it.isDigit() || it.isWhitespace() }) words += word
            }
        }
        val result = words.take(MaxKeywords)
        platformSync(cache) { cache[title] = result }
        return result
    }
}

/** Taste weight of one reading session: zero for a glance, then growing with minutes read and the share of pages reached. */
fun readingEngagement(millis: Long, completion: Double): Double {
    if (millis < 10_000L && completion < 0.1) return 0.0
    val minutes = millis / 60_000.0
    return 1.0 + 2.0 * (1.0 - exp(-minutes / 4.0)) + 1.5 * completion.coerceIn(0.0, 1.0).pow(2)
}
