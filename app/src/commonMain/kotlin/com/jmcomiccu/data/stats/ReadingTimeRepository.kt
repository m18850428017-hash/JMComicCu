package com.jmcomiccu.data.stats

import com.jmcomiccu.data.TextStore
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/**
 * Reading time on this device. Time is split by local hour and day; a day whose total reaches the
 * goal is recorded as a check-in. Writes run on [scope], or right away when it is null.
 */
class ReadingTimeRepository(
    private val store: TextStore,
    private val scope: CoroutineScope? = null,
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private val mutable = MutableStateFlow(decode(store.read()))
    private val writeLock = Mutex()

    val log: StateFlow<ReadingLog> = mutable.asStateFlow()

    /** Current local epoch day. */
    fun today(): Long = epochDay(clock(), zone())

    /**
     * Adds [millis] of reading of [album] that ended now and [pages] page turns.
     * [newSession] counts one more opening of the album.
     */
    fun add(album: AlbumRef, millis: Long, pages: Int = 0, newSession: Boolean = false) {
        if (album.albumId.isBlank() || (millis <= 0L && pages <= 0)) return
        val end = clock()
        val zone = zone()
        val counted = millis.coerceIn(0L, MaxAddMillis)
        change { log ->
            val days = log.days.toMutableMap()
            val hours = MutableList(24) { log.hour(it) }
            val touched = mutableSetOf<Long>()
            sliceByHour(end - counted, end, zone) { day, hour, slice ->
                val current = days[day] ?: DayTime()
                days[day] = current.copy(
                    millis = current.millis + slice,
                    albums = current.albums + (album.albumId to (current.albums[album.albumId] ?: 0L) + slice),
                )
                hours[hour] += slice
                touched += day
            }
            val endDay = epochDay(end, zone)
            if (pages > 0) {
                val current = days[endDay] ?: DayTime()
                days[endDay] = current.copy(pages = current.pages + pages)
            }
            val previous = log.albums[album.albumId] ?: AlbumTime(firstAt = end)
            val albumTime = previous.copy(
                title = album.title.ifBlank { previous.title },
                coverUrl = album.coverUrl.ifBlank { previous.coverUrl },
                author = album.author.ifBlank { previous.author },
                millis = previous.millis + counted,
                pages = previous.pages + pages.coerceAtLeast(0),
                sessions = previous.sessions + if (newSession) 1 else 0,
                firstAt = previous.firstAt.takeIf { it > 0L } ?: end,
                lastAt = end,
            )
            val reached = touched.filter { (days[it]?.millis ?: 0L) >= log.goalMillis }
            log.copy(
                days = prune(days, endDay),
                albums = log.albums + (album.albumId to albumTime),
                hours = hours,
                checkIns = (log.checkIns + reached).distinct().sorted(),
            )
        }
    }

    /** Sets the daily goal; today becomes a check-in when it already reaches the new goal. */
    fun setGoal(minutes: Int) {
        val today = today()
        change { log ->
            val updated = log.copy(goalMinutes = minutes.coerceIn(1, 24 * 60))
            if (updated.day(today).millis >= updated.goalMillis && !updated.checkedIn(today)) {
                updated.copy(checkIns = (updated.checkIns + today).sorted())
            } else {
                updated
            }
        }
    }

    /** Marks the check-in animation of [epochDay] as shown. */
    fun markCelebrated(epochDay: Long) {
        if (mutable.value.celebratedDay == epochDay) return
        change { it.copy(celebratedDay = epochDay) }
    }

    /** Removes [albumId] from the album totals and the daily album lists; day totals stay. */
    fun forget(albumId: String) = change { log ->
        log.copy(
            albums = log.albums - albumId,
            days = log.days.mapValues { (_, day) -> if (albumId in day.albums) day.copy(albums = day.albums - albumId) else day },
        )
    }

    /** Deletes all reading time; the goal stays. */
    fun clear() = change { ReadingLog(goalMinutes = it.goalMinutes) }

    /**
     * Merges [incoming] from a backup: each day, album and hour keeps the larger of its two values,
     * and check-ins are combined. Returns the number of days that were not in the log before.
     */
    fun merge(incoming: ReadingLog): Int {
        var added = 0
        change { log ->
            added = incoming.days.keys.count { it !in log.days }
            val days = (log.days.keys + incoming.days.keys).associateWith { day ->
                val mine = log.days[day]
                val theirs = incoming.days[day]
                when {
                    mine == null -> theirs!!
                    theirs == null -> mine
                    theirs.millis > mine.millis -> theirs
                    else -> mine
                }
            }
            val albums = (log.albums.keys + incoming.albums.keys).associateWith { id ->
                val mine = log.albums[id]
                val theirs = incoming.albums[id]
                when {
                    mine == null -> theirs!!
                    theirs == null -> mine
                    theirs.millis > mine.millis -> theirs
                    else -> mine
                }
            }
            log.copy(
                days = days,
                albums = albums,
                hours = List(24) { maxOf(log.hour(it), incoming.hour(it)) },
                checkIns = (log.checkIns + incoming.checkIns).distinct().sorted(),
            )
        }
        return added
    }

    private fun change(transform: (ReadingLog) -> ReadingLog) {
        mutable.update(transform)
        val scope = scope
        if (scope == null) {
            store.write(encode(mutable.value))
        } else {
            scope.launch(Dispatchers.Default) { writeLock.withLock { store.write(encode(mutable.value)) } }
        }
    }

    /** Drops the album lists of days older than [DetailDays]; their totals stay. */
    private fun prune(days: Map<Long, DayTime>, today: Long): Map<Long, DayTime> {
        val limit = today - DetailDays
        if (days.none { (day, value) -> day < limit && value.albums.isNotEmpty() }) return days
        return days.mapValues { (day, value) -> if (day < limit) value.copy(albums = emptyMap()) else value }
    }

    private fun encode(log: ReadingLog): String = JsonFormat.encodeToString(ReadingLog.serializer(), log)

    private fun decode(text: String?): ReadingLog =
        text?.let { runCatching { JsonFormat.decodeFromString(ReadingLog.serializer(), it) }.getOrNull() } ?: ReadingLog()

    private companion object {
        const val MaxAddMillis = 6 * ReadingLog.HourMillis
        const val DetailDays = 400L
        val JsonFormat = Json { ignoreUnknownKeys = true }
    }
}

/** Local epoch day of [millis]. */
fun epochDay(millis: Long, zone: TimeZone): Long = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone).date.toEpochDays()

/** Splits [start, end) at local hour boundaries and passes each piece's epoch day, hour and length. */
internal inline fun sliceByHour(start: Long, end: Long, zone: TimeZone, action: (day: Long, hour: Int, millis: Long) -> Unit) {
    var from = start
    while (from < end) {
        val instant = Instant.fromEpochMilliseconds(from)
        val time = instant.toLocalDateTime(zone)
        val offsetSeconds = zone.offsetAt(instant).totalSeconds
        val secondsIntoHour = ((from / 1000L + offsetSeconds) % 3600L + 3600L) % 3600L
        val nextHour = if (secondsIntoHour == 0L) (from / 1000L + 3600L) * 1000L else (from / 1000L + (3600L - secondsIntoHour)) * 1000L
        val to = minOf(end, nextHour)
        action(time.date.toEpochDays(), time.hour, to - from)
        from = to
    }
}
