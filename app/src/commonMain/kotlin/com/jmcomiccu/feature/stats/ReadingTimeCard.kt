package com.jmcomiccu.feature.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmcomiccu.R
import com.jmcomiccu.core.vector
import com.jmcomiccu.data.stats.ReadingLog
import com.jmcomiccu.data.stats.ReadingStats
import com.jmcomiccu.data.stats.ReadingTimeRepository
import com.jmcomiccu.data.stats.StatsRange
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.Text
import com.zeroui.kit.theme.ZeroTheme
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward

/** Short reading duration such as "42 分钟" or "3 小时 5 分". */
@Composable
internal fun durationText(millis: Long): String {
    val minutes = millis / ReadingLog.MinuteMillis
    return when {
        millis in 1 until ReadingLog.MinuteMillis -> stringResource(R.string.duration_under_minute)
        minutes < 60 -> stringResource(R.string.duration_minutes, minutes.toInt())
        minutes % 60 == 0L -> stringResource(R.string.duration_hours, (minutes / 60).toInt())
        else -> stringResource(R.string.duration_hours_minutes, (minutes / 60).toInt(), (minutes % 60).toInt())
    }
}

/** Number and unit of a duration for large figures: whole minutes below an hour, hours with one decimal above. */
@Composable
internal fun durationParts(millis: Float): Pair<String, String> =
    if (millis < ReadingLog.HourMillis) {
        (millis / ReadingLog.MinuteMillis).toInt().toString() to stringResource(R.string.reading_time_unit_min)
    } else {
        String.format(Locale.ROOT, "%.1f", millis / ReadingLog.HourMillis) to stringResource(R.string.reading_time_unit_hour)
    }

/** Large animated figure with a small unit after it. */
@Composable
internal fun DurationFigure(millis: Long, numberSize: Int, modifier: Modifier = Modifier, delayMillis: Int = 0) {
    val value by rememberCountUp(millis.toFloat(), durationMillis = 1300, delayMillis = delayMillis)
    val (number, unit) = durationParts(value)
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Text(
            text = number,
            fontSize = numberSize.sp,
            fontWeight = FontWeight.Bold,
            color = ZeroTheme.colors.content,
            maxLines = 1,
        )
        Text(
            text = unit,
            style = ZeroTheme.typography.caption,
            fontWeight = FontWeight.Medium,
            color = ZeroTheme.colors.contentMuted,
            modifier = Modifier.padding(start = 3.dp, bottom = (numberSize / 7).dp),
            maxLines = 1,
        )
    }
}

/** Plays the check-in burst once per day; returns the trigger for [ProgressRing]. */
@Composable
internal fun rememberCheckInBurst(repository: ReadingTimeRepository, log: ReadingLog, today: Long, delayMillis: Long = 1_400L): Int {
    var burst by remember { mutableIntStateOf(0) }
    val due = log.checkedIn(today) && log.celebratedDay != today
    LaunchedEffect(due, today) {
        if (!due) return@LaunchedEffect
        delay(delayMillis)
        burst++
        repository.markCelebrated(today)
    }
    return burst
}

/** Mine tab card: today's ring, the streak, the last seven days and an entry to the statistics page. */
@Composable
fun ReadingTimeCard(repository: ReadingTimeRepository, log: ReadingLog, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val today = remember(log) { repository.today() }
    val todayMillis = log.day(today).millis
    val streak = remember(log, today) { ReadingStats.streak(log, today) }
    val week = remember(log, today) { ReadingStats.bars(log, StatsRange.Week, today) }
    val weekMillis = week.sumOf { it.millis }
    val checked = log.checkedIn(today)
    val burst = rememberCheckInBurst(repository, log, today)
    val locale = LocalConfiguration.current.locales[0]
    val labels = remember(week, locale) {
        week.map { LocalDate.ofEpochDay(it.start).dayOfWeek.getDisplayName(TextStyle.NARROW, locale) }
    }
    Card(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(
                progress = todayMillis.toFloat() / log.goalMillis,
                strokeWidth = 9.dp,
                celebrate = burst,
                modifier = Modifier.size(92.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val value by rememberCountUp((todayMillis / ReadingLog.MinuteMillis).toFloat(), delayMillis = 120)
                    Text(text = value.toInt().toString(), fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        text = stringResource(R.string.reading_time_unit_min),
                        fontSize = 10.sp,
                        color = ZeroTheme.colors.contentMuted,
                        maxLines = 1,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.reading_time_title),
                        style = ZeroTheme.typography.body,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = MiuixIcons.Symbol.ChevronForward.vector(),
                        contentDescription = null,
                        tint = ZeroTheme.colors.contentMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = when {
                        log.empty -> stringResource(R.string.reading_time_empty)
                        checked -> stringResource(R.string.reading_time_checked)
                        else -> stringResource(R.string.reading_time_left, durationText((log.goalMillis - todayMillis).coerceAtLeast(ReadingLog.MinuteMillis)))
                    },
                    style = ZeroTheme.typography.caption,
                    color = if (checked) ZeroTheme.colors.accent else ZeroTheme.colors.contentMuted,
                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(
                        stringResource(R.string.reading_time_streak, streak.current),
                        stringResource(R.string.reading_time_week, durationText(weekMillis)),
                    ).joinToString(" · "),
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                MiniWeek(week.map { it.millis }, labels, log.goalMillis)
            }
        }
    }
}

/** Seven small bars with weekday initials; today in full accent. */
@Composable
private fun MiniWeek(values: List<Long>, labels: List<String>, goalMillis: Long) {
    val entrance by rememberEntrance(values.size, 900, delayMillis = 200)
    val max = maxOf(values.maxOrNull() ?: 0L, goalMillis).toFloat()
    val accent = ZeroTheme.colors.accent
    val track = ZeroTheme.colors.outline.copy(alpha = 0.4f)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        values.forEachIndexed { index, value ->
            val last = index == values.lastIndex
            val color = when {
                value <= 0L -> track
                last -> accent
                else -> accent.copy(alpha = 0.35f)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.size(width = 10.dp, height = 26.dp)) {
                    val local = (entrance * (1f + values.size * 0.08f) - index * 0.08f).coerceIn(0f, 1f)
                    val grow = if (local >= 1f) 1f else backOut(local)
                    val height = if (value > 0L) {
                        maxOf(size.height * (value / max) * grow, size.width * local)
                    } else {
                        size.width * 0.6f * local
                    }
                    drawRoundRect(color, Offset(0f, size.height - height), Size(size.width, height), CornerRadius(size.width / 2f))
                }
                Text(
                    text = labels.getOrElse(index) { "" },
                    fontSize = 9.sp,
                    color = if (last) accent else ZeroTheme.colors.contentMuted,
                    modifier = Modifier.padding(top = 3.dp),
                    maxLines = 1,
                )
            }
        }
    }
}
