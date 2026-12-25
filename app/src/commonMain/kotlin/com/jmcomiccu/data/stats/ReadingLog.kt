package com.jmcomiccu.data.stats

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** Reading time of one album over all days. */
@Immutable
@Serializable
data class AlbumTime(
    val title: String = "",
    val coverUrl: String = "",
    val author: String = "",
    val millis: Long = 0L,
    val pages: Int = 0,
    val sessions: Int = 0,
    val firstAt: Long = 0L,
    val lastAt: Long = 0L,
)

/** Reading on one day. */
@Immutable
@Serializable
data class DayTime(
    val millis: Long = 0L,
    val pages: Int = 0,
    /** Reading time per album id. */
    val albums: Map<String, Long> = emptyMap(),
)

/** Local reading time log: days keyed by epoch day, albums by id, and time per hour of the day. */
@Immutable
@Serializable
data class ReadingLog(
    val days: Map<Long, DayTime> = emptyMap(),
    val albums: Map<String, AlbumTime> = emptyMap(),
    val hours: List<Long> = EmptyHours,
    /** Sorted epoch days on which the daily goal was reached. */
    val checkIns: List<Long> = emptyList(),
    val goalMinutes: Int = DefaultGoalMinutes,
    /** Epoch day whose check-in animation was already shown. */
    val celebratedDay: Long = -1L,
) {
    val goalMillis: Long get() = goalMinutes * MinuteMillis

    val empty: Boolean get() = days.isEmpty() && albums.isEmpty()

    fun day(epochDay: Long): DayTime = days[epochDay] ?: DayTime()

    fun checkedIn(epochDay: Long): Boolean = checkIns.binarySearch(epochDay) >= 0

    /** Time of [hour] (0-23); zero for a malformed log. */
    fun hour(hour: Int): Long = hours.getOrElse(hour) { 0L }

    companion object {
        const val DefaultGoalMinutes = 20
        const val MinuteMillis = 60_000L
        const val HourMillis = 60 * MinuteMillis
        val GoalOptions = listOf(10, 20, 30, 45, 60)
        val EmptyHours: List<Long> = List(24) { 0L }
    }
}

/** Album fields stored with its reading time. */
data class AlbumRef(
    val albumId: String,
    val title: String,
    val coverUrl: String,
    val author: String = "",
)
