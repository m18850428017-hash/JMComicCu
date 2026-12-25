package com.jmcomiccu.data.stats

import androidx.compose.runtime.Immutable
import com.jmcomiccu.data.stats.ReadingLog.Companion.HourMillis
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus

/** Period of the statistics page. */
enum class StatsRange(val days: Int?) {
    Week(7),
    Month(30),
    All(null),
}

/** Check-in streaks in days. */
@Immutable
data class Streak(val current: Int, val longest: Int, val total: Int)

/** Totals of one period. */
@Immutable
data class RangeSummary(
    val millis: Long,
    val albums: Int,
    val pages: Int,
    val activeDays: Int,
    val dailyAverage: Long,
)

/** Reading time of one album in a period. */
@Immutable
data class AlbumShare(val albumId: String, val album: AlbumTime, val millis: Long)

/** One bar of the trend chart: a day, or a month when [month] is set. */
@Immutable
data class StatsBar(val start: Long, val millis: Long, val month: Boolean = false)

/** One cell of the check-in calendar. */
@Immutable
data class HeatCell(val day: Long, val millis: Long, val level: Int, val checkedIn: Boolean, val future: Boolean)

/** Milestone kinds with their tier thresholds. */
enum class BadgeKind(val tiers: List<Long>, val time: Boolean) {
    Hours(listOf(1L, 10L, 50L, 100L, 300L).map { it * HourMillis }, time = true),
    Streak(listOf(3L, 7L, 30L, 100L), time = false),
    Albums(listOf(10L, 50L, 200L, 500L), time = false),
    NightOwl(listOf(1L, 5L, 20L).map { it * HourMillis }, time = true),
    EarlyBird(listOf(1L, 5L, 20L).map { it * HourMillis }, time = true),
    Devotion(listOf(1L, 3L, 10L).map { it * HourMillis }, time = true),
}

/** Progress of one milestone. */
@Immutable
data class Badge(val kind: BadgeKind, val value: Long) {
    /** Number of tiers reached; zero while locked. */
    val tier: Int get() = kind.tiers.count { value >= it }
    val maxed: Boolean get() = tier == kind.tiers.size
    val next: Long? get() = kind.tiers.getOrNull(tier)

    /** Progress from the reached tier to the next one. */
    val fraction: Float get() {
        val next = next ?: return 1f
        val from = kind.tiers.getOrNull(tier - 1) ?: 0L
        return ((value - from).toFloat() / (next - from)).coerceIn(0f, 1f)
    }
}

/** Figures derived from a [ReadingLog]. */
object ReadingStats {
    /** Albums with less time than this are not counted as read. */
    const val ReadAlbumMillis = 60_000L
    val NightHours = 0..4
    val MorningHours = 5..7

    /** Current, longest and total check-ins; today keeps the current streak open until it ends. */
    fun streak(log: ReadingLog, today: Long): Streak {
        val days = log.checkIns
        var longest = 0
        var run = 0
        var previous = Long.MIN_VALUE
        for (day in days) {
            run = if (day == previous + 1) run + 1 else 1
            longest = maxOf(longest, run)
            previous = day
        }
        var current = 0
        var cursor = if (log.checkedIn(today)) today else today - 1
        while (log.checkedIn(cursor)) {
            current++
            cursor--
        }
        return Streak(current = current, longest = longest, total = days.size)
    }

    /** Days of [range] ending at [today]; null for [StatsRange.All]. */
    fun rangeDays(range: StatsRange, today: Long): LongRange? = range.days?.let { (today - it + 1)..today }

    fun summary(log: ReadingLog, range: StatsRange, today: Long): RangeSummary {
        val days = rangeDays(range, today)
        val entries = if (days == null) log.days.values.toList() else days.mapNotNull { log.days[it] }
        val millis = entries.sumOf { it.millis }
        val span = when {
            days != null -> range.days!!.toLong()
            log.days.isEmpty() -> 1L
            else -> today - log.days.keys.min() + 1
        }
        val albums = if (days == null) {
            log.albums.values.count { it.millis >= ReadAlbumMillis }
        } else {
            entries.flatMap { it.albums.keys }.distinct().size
        }
        return RangeSummary(
            millis = millis,
            albums = albums,
            pages = entries.sumOf { it.pages },
            activeDays = entries.count { it.millis > 0L },
            dailyAverage = millis / span.coerceAtLeast(1L),
        )
    }

    /** Albums of [range] with the most time first. */
    fun albums(log: ReadingLog, range: StatsRange, today: Long, limit: Int = 30): List<AlbumShare> {
        val days = rangeDays(range, today)
        val totals: Map<String, Long> = if (days == null) {
            log.albums.mapValues { it.value.millis }
        } else {
            buildMap {
                days.forEach { day -> log.days[day]?.albums?.forEach { (id, millis) -> put(id, (get(id) ?: 0L) + millis) } }
            }
        }
        return totals.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }
            .take(limit)
            .map { (id, millis) -> AlbumShare(id, log.albums[id] ?: AlbumTime(), millis) }
    }

    /** Daily bars for a week or a month; monthly bars of the last twelve months for [StatsRange.All]. */
    fun bars(log: ReadingLog, range: StatsRange, today: Long): List<StatsBar> {
        val days = rangeDays(range, today)
        if (days != null) return days.map { StatsBar(it, log.day(it).millis) }
        val todayDate = LocalDate.fromEpochDays(today)
        val current = YearMonth(todayDate.year, todayDate.month.ordinal + 1)
        val totals = log.days.entries.groupBy({ entry -> LocalDate.fromEpochDays(entry.key).let { YearMonth(it.year, it.month.ordinal + 1) } }, { it.value.millis })
        return (MonthBars - 1 downTo 0).map { back ->
            val month = current.minus(back, DateTimeUnit.MONTH)
            StatsBar(LocalDate(month.year, month.month.ordinal + 1, 1).toEpochDays(), totals[month]?.sum() ?: 0L, month = true)
        }
    }

    /** Intensity 0-4 of a day: none, under half the goal, under the goal, the goal, twice the goal. */
    fun level(millis: Long, goalMillis: Long): Int = when {
        millis <= 0L -> 0
        millis < goalMillis / 2 -> 1
        millis < goalMillis -> 2
        millis < goalMillis * 2 -> 3
        else -> 4
    }

    /** Calendar of [weeks] Monday-first columns ending with the week of [today]. */
    fun heatmap(log: ReadingLog, today: Long, weeks: Int): List<List<HeatCell>> {
        val date = LocalDate.fromEpochDays(today)
        val monday = date.minus((date.dayOfWeek.isoDayNumber - 1).toLong(), DateTimeUnit.DAY).toEpochDays()
        val first = monday - (weeks - 1) * 7L
        return (0 until weeks).map { week ->
            (0 until 7).map { weekday ->
                val day = first + week * 7L + weekday
                val millis = log.day(day).millis
                HeatCell(
                    day = day,
                    millis = millis,
                    level = level(millis, log.goalMillis),
                    checkedIn = log.checkedIn(day),
                    future = day > today,
                )
            }
        }
    }

    /** Hour of the day with the most reading; null without data. */
    fun peakHour(log: ReadingLog): Int? = (0 until 24).maxByOrNull { log.hour(it) }?.takeIf { log.hour(it) > 0L }

    fun badges(log: ReadingLog, today: Long): List<Badge> {
        val streak = streak(log, today)
        return listOf(
            Badge(BadgeKind.Hours, log.days.values.sumOf { it.millis }),
            Badge(BadgeKind.Streak, streak.longest.toLong()),
            Badge(BadgeKind.Albums, log.albums.values.count { it.millis >= ReadAlbumMillis }.toLong()),
            Badge(BadgeKind.NightOwl, NightHours.sumOf { log.hour(it) }),
            Badge(BadgeKind.EarlyBird, MorningHours.sumOf { log.hour(it) }),
            Badge(BadgeKind.Devotion, log.albums.values.maxOfOrNull { it.millis } ?: 0L),
        )
    }

    private const val MonthBars = 12
}
