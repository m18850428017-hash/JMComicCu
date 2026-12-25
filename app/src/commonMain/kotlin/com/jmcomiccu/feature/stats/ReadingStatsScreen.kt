package com.jmcomiccu.feature.stats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.R
import com.jmcomiccu.core.vector
import com.jmcomiccu.data.stats.AlbumShare
import com.jmcomiccu.data.stats.Badge
import com.jmcomiccu.data.stats.BadgeKind
import com.jmcomiccu.data.stats.HeatCell
import com.jmcomiccu.data.stats.RangeSummary
import com.jmcomiccu.data.stats.ReadingLog
import com.jmcomiccu.data.stats.ReadingStats
import com.jmcomiccu.data.stats.ReadingTimeRepository
import com.jmcomiccu.data.stats.StatsBar
import com.jmcomiccu.data.stats.StatsRange
import com.jmcomiccu.data.stats.Streak
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.comic.ComicCover
import com.jmcomiccu.feature.explore.BlockEdge
import com.jmcomiccu.feature.explore.listPadding
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.motion.ZeroMotion
import com.zeroui.kit.theme.ZeroTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Rocket
import top.yukonga.miuix.kmp.icon.symbol.Sleep
import top.yukonga.miuix.kmp.icon.symbol.Starred
import top.yukonga.miuix.kmp.icon.symbol.Timer

private const val HeatWeeks = 18
private const val RankingLimit = 30

/** Reading time statistics: today's goal ring, streaks, trend, check-in calendar, time of day, ranking and milestones. */
@Composable
fun ReadingStatsScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val repository = appContainer().readingTime
    val log by repository.log.collectAsStateWithLifecycle()
    val today = remember(log) { repository.today() }
    var range by rememberSaveable { mutableStateOf(StatsRange.Week) }
    var selectedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf<AlbumShare?>(null) }
    val streak = remember(log, today) { ReadingStats.streak(log, today) }
    val summary = remember(log, range, today) { ReadingStats.summary(log, range, today) }
    val bars = remember(log, range, today) { ReadingStats.bars(log, range, today) }
    val ranking = remember(log, range, today) { ReadingStats.albums(log, range, today, RankingLimit) }
    val heat = remember(log, today) { ReadingStats.heatmap(log, today, HeatWeeks) }
    val badges = remember(log, today) { ReadingStats.badges(log, today) }
    val peak = remember(log) { ReadingStats.peakHour(log) }

    ZeroPageFrame(title = stringResource(R.string.reading_time_title), onBack = onBack) { padding ->
        LazyColumn(contentPadding = listPadding(padding)) {
            item(key = "hero") { Hero(repository, log, today, streak) }
            item(key = "goal") { GoalCard(log.goalMinutes, repository::setGoal) }
            item(key = "range") {
                SlidingSegments(
                    options = listOf(
                        stringResource(R.string.stats_range_week),
                        stringResource(R.string.stats_range_month),
                        stringResource(R.string.stats_range_all),
                    ),
                    selected = range.ordinal,
                    onSelect = { range = StatsRange.entries[it] },
                    modifier = Modifier.padding(horizontal = BlockEdge, vertical = 12.dp),
                )
            }
            item(key = "summary") { SummaryCard(summary) }
            item(key = "trend-title") { SectionTitle(stringResource(R.string.stats_trend)) }
            item(key = "trend") { TrendCard(bars, range, log.goalMillis) }
            item(key = "calendar-title") { SectionTitle(stringResource(R.string.stats_calendar)) }
            item(key = "calendar") {
                CalendarCard(heat, today, selectedDay, onSelect = { selectedDay = if (selectedDay == it.day) null else it.day })
            }
            item(key = "hours-title") { SectionTitle(stringResource(R.string.stats_hours)) }
            item(key = "hours") { HoursCard(log, peak) }
            item(key = "ranking-title") { SectionTitle(stringResource(R.string.stats_ranking)) }
            item(key = "ranking") {
                RankingCard(
                    ranking = ranking,
                    range = range,
                    total = summary.millis,
                    onOpen = { onNavigate(AppRoute.AlbumDetail(it.albumId)) },
                    onForget = { forgetting = it },
                )
            }
            item(key = "badges-title") { SectionTitle(stringResource(R.string.stats_badges)) }
            item(key = "badges") { BadgeGrid(badges) }
            if (!log.empty) {
                item(key = "clear") {
                    Card(
                        modifier = Modifier.padding(horizontal = BlockEdge, vertical = 12.dp),
                        contentPadding = PaddingValues(vertical = 16.dp),
                        onClick = { clearing = true },
                    ) {
                        Text(
                            text = stringResource(R.string.stats_clear),
                            color = ZeroTheme.colors.danger,
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
    if (clearing) {
        ConfirmDialog(
            title = stringResource(R.string.stats_clear),
            message = stringResource(R.string.stats_clear_message),
            onDismiss = { clearing = false },
            onConfirm = {
                clearing = false
                repository.clear()
            },
        )
    }
    forgetting?.let { share ->
        ConfirmDialog(
            title = stringResource(R.string.stats_forget),
            message = stringResource(R.string.stats_forget_message, share.album.title.ifBlank { share.albumId }),
            onDismiss = { forgetting = null },
            onConfirm = {
                forgetting = null
                repository.forget(share.albumId)
            },
        )
    }
}

@Composable
private fun Hero(repository: ReadingTimeRepository, log: ReadingLog, today: Long, streak: Streak) {
    val todayMillis = log.day(today).millis
    val checked = log.checkedIn(today)
    val burst = rememberCheckInBurst(repository, log, today, delayMillis = 1_600L)
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProgressRing(
            progress = todayMillis.toFloat() / log.goalMillis,
            strokeWidth = 18.dp,
            celebrate = burst,
            modifier = Modifier.size(248.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.reading_time_today),
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                )
                DurationFigure(todayMillis, numberSize = 46, delayMillis = 120)
                Text(
                    text = stringResource(R.string.reading_time_goal, log.goalMinutes),
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        StatusPill(checked = checked, justCelebrated = burst > 0, leftMillis = log.goalMillis - todayMillis)
        Spacer(Modifier.height(14.dp))
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = BlockEdge, vertical = 6.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StreakColumn(streak.current, stringResource(R.string.stats_streak_current), highlight = streak.current > 0, Modifier.weight(1f))
                ColumnDivider()
                StreakColumn(streak.longest, stringResource(R.string.stats_streak_longest), highlight = false, Modifier.weight(1f))
                ColumnDivider()
                StreakColumn(streak.total, stringResource(R.string.stats_checkin_total), highlight = false, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatusPill(checked: Boolean, justCelebrated: Boolean, leftMillis: Long) {
    AnimatedContent(
        targetState = checked to justCelebrated,
        transitionSpec = {
            (fadeIn(tween(260)) + scaleIn(spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.7f))
                .togetherWith(fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.9f))
        },
        label = "status",
    ) { (done, celebrated) ->
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (done) ZeroTheme.colors.accentContainer else ZeroTheme.colors.outline.copy(alpha = 0.14f))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (done) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Ok.vector(),
                    contentDescription = null,
                    tint = ZeroTheme.colors.accent,
                    modifier = Modifier.size(15.dp).padding(end = 1.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = when {
                    done && celebrated -> stringResource(R.string.stats_celebrate)
                    done -> stringResource(R.string.reading_time_checked)
                    else -> stringResource(R.string.reading_time_left, durationText(leftMillis.coerceAtLeast(ReadingLog.MinuteMillis)))
                },
                style = ZeroTheme.typography.label,
                fontWeight = FontWeight.SemiBold,
                color = if (done) ZeroTheme.colors.onAccentContainer else ZeroTheme.colors.contentMuted,
            )
        }
    }
}

@Composable
private fun StreakColumn(days: Int, label: String, highlight: Boolean, modifier: Modifier = Modifier) {
    val value by rememberCountUp(days.toFloat(), delayMillis = 250)
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value.toInt().toString(),
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = if (highlight) ZeroTheme.colors.accent else ZeroTheme.colors.content,
            )
            Text(
                text = stringResource(R.string.stats_days_unit),
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                modifier = Modifier.padding(start = 2.dp, bottom = 4.dp),
            )
        }
        Text(text = label, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted, maxLines = 1)
    }
}

@Composable
private fun ColumnDivider() {
    Box(Modifier.width(1.dp).height(30.dp).background(ZeroTheme.colors.outline.copy(alpha = 0.3f)))
}

@Composable
private fun GoalCard(goalMinutes: Int, onGoal: (Int) -> Unit) {
    val options = ReadingLog.GoalOptions
    val selected = options.indexOf(goalMinutes).takeIf { it >= 0 }
        ?: options.indices.minBy { kotlin.math.abs(options[it] - goalMinutes) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = BlockEdge, vertical = 6.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Medal(MiuixIcons.Symbol.Timer.vector(), unlocked = true, maxed = false)
            Column(modifier = Modifier.padding(start = 12.dp)) {
                Text(text = stringResource(R.string.stats_goal_title), style = ZeroTheme.typography.body, fontWeight = FontWeight.SemiBold)
                Text(
                    text = stringResource(R.string.stats_goal_hint),
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        SlidingSegments(
            options = options.map { stringResource(R.string.stats_goal_option, it) },
            selected = selected,
            onSelect = { onGoal(options[it]) },
            trackColor = ZeroTheme.colors.page,
            indicatorColor = ZeroTheme.colors.accent,
            selectedTextColor = ZeroTheme.colors.onAccent,
            height = 38.dp,
        )
    }
}

@Composable
private fun SummaryCard(summary: RangeSummary) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = BlockEdge, vertical = 6.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            SummaryCell(stringResource(R.string.stats_total), Modifier.weight(1f)) { DurationFigure(summary.millis, numberSize = 24) }
            SummaryCell(stringResource(R.string.stats_daily_average), Modifier.weight(1f)) { DurationFigure(summary.dailyAverage, numberSize = 24, delayMillis = 80) }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            SummaryCell(stringResource(R.string.stats_albums), Modifier.weight(1f)) { CountFigure(summary.albums, delayMillis = 160) }
            SummaryCell(stringResource(R.string.stats_pages), Modifier.weight(1f)) { CountFigure(summary.pages, delayMillis = 240) }
        }
    }
}

@Composable
private fun SummaryCell(label: String, modifier: Modifier = Modifier, value: @Composable () -> Unit) {
    Column(modifier) {
        Text(text = label, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted)
        Spacer(Modifier.height(2.dp))
        value()
    }
}

@Composable
private fun CountFigure(count: Int, delayMillis: Int = 0) {
    val value by rememberCountUp(count.toFloat(), delayMillis = delayMillis)
    Text(text = value.toInt().toString(), fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
}

@Composable
private fun TrendCard(bars: List<StatsBar>, range: StatsRange, goalMillis: Long) {
    val locale = currentLocale()
    val labels = remember(bars, locale) {
        bars.mapIndexed { index, bar ->
            val date = LocalDate.ofEpochDay(bar.start)
            when {
                bar.month -> if ((bars.lastIndex - index) % 2 == 0) date.month.getDisplayName(TextStyle.SHORT, locale) else null
                bars.size <= 7 -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                (bars.lastIndex - index) % 5 == 0 -> date.dayOfMonth.toString()
                else -> null
            }
        }
    }
    val texts = bars.map { durationText(it.millis) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = BlockEdge, vertical = 6.dp),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
    ) {
        TrendBars(
            bars = bars,
            labels = labels,
            valueTexts = texts,
            goalMillis = goalMillis.takeIf { range != StatsRange.All },
            goalLabel = stringResource(R.string.stats_goal_line),
        )
    }
}

@Composable
private fun CalendarCard(columns: List<List<HeatCell>>, today: Long, selected: Long?, onSelect: (HeatCell) -> Unit) {
    val locale = currentLocale()
    val monthLabels = remember(columns, locale) {
        var lastLabelled = -3
        columns.mapIndexed { index, week ->
            val month = LocalDate.ofEpochDay(week.first().day).month
            val previous = columns.getOrNull(index - 1)?.let { LocalDate.ofEpochDay(it.first().day).month }
            if ((index == 0 || month != previous) && index - lastLabelled >= 3) {
                lastLabelled = index
                month.getDisplayName(TextStyle.SHORT, locale)
            } else {
                null
            }
        }
    }
    val checkIns = columns.sumOf { week -> week.count { it.checkedIn } }
    val cell = columns.flatten().firstOrNull { it.day == selected }
    val formatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = BlockEdge, vertical = 6.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        Text(
            text = stringResource(R.string.stats_calendar_summary, HeatWeeks, checkIns),
            style = ZeroTheme.typography.body,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(12.dp))
        CheckInHeatmap(columns = columns, monthLabels = monthLabels, today = today, selected = selected, onSelect = onSelect)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val dayText = if (cell == null) {
                stringResource(R.string.stats_calendar_hint)
            } else {
                val date = LocalDate.ofEpochDay(cell.day).format(formatter)
                stringResource(
                    if (cell.checkedIn) R.string.stats_day_checked else R.string.stats_day_plain,
                    date,
                    durationText(cell.millis),
                )
            }
            AnimatedContent(
                targetState = dayText,
                transitionSpec = { ZeroMotion.textTicker() },
                modifier = Modifier.weight(1f),
                label = "day",
            ) { text ->
                Text(
                    text = text,
                    style = ZeroTheme.typography.caption,
                    color = if (cell != null) ZeroTheme.colors.content else ZeroTheme.colors.contentMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HeatLegend(stringResource(R.string.stats_calendar_less), stringResource(R.string.stats_calendar_more), Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun HoursCard(log: ReadingLog, peak: Int?) {
    val now = remember { LocalTime.now() }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = BlockEdge, vertical = 6.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        HourDial(
            hours = log.hours,
            peak = peak,
            nowHour = now.hour + now.minute / 60f,
            modifier = Modifier.size(232.dp).align(Alignment.CenterHorizontally),
        ) {
            if (peak != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.stats_hours_peak_label),
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.contentMuted,
                    )
                    Text(text = hourLabel(peak), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (peak == null) {
                stringResource(R.string.stats_hours_none)
            } else {
                stringResource(R.string.stats_hours_peak, "${hourLabel(peak)}–${hourLabel((peak + 1) % 24)}")
            },
            style = ZeroTheme.typography.caption,
            color = ZeroTheme.colors.contentMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun hourLabel(hour: Int): String = String.format(Locale.ROOT, "%02d:00", hour)

@Composable
private fun RankingCard(
    ranking: List<AlbumShare>,
    range: StatsRange,
    total: Long,
    onOpen: (AlbumShare) -> Unit,
    onForget: (AlbumShare) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = BlockEdge, vertical = 6.dp),
        contentPadding = PaddingValues(vertical = 6.dp),
    ) {
        AnimatedContent(targetState = range to ranking, transitionSpec = { ZeroMotion.fadeThrough() }, label = "ranking") { (shown, rows) ->
            Column {
                if (rows.isEmpty()) {
                    Text(
                        text = stringResource(R.string.stats_ranking_empty),
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.contentMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    )
                }
                val top = rows.firstOrNull()?.millis ?: 1L
                rows.forEachIndexed { index, share ->
                    RankingRow(index + 1, share, top, total, shown, onClick = { onOpen(share) }, onLongClick = { onForget(share) })
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RankingRow(
    rank: Int,
    share: AlbumShare,
    top: Long,
    total: Long,
    range: StatsRange,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = rank.toString(),
            fontSize = if (rank <= 3) 18.sp else 14.sp,
            fontWeight = if (rank <= 3) FontWeight.Bold else FontWeight.Medium,
            color = if (rank <= 3) ZeroTheme.colors.accent else ZeroTheme.colors.contentMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(26.dp),
        )
        ComicCover(url = share.album.coverUrl, modifier = Modifier.padding(start = 6.dp).width(42.dp))
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = share.album.title.ifBlank { share.albumId },
                style = ZeroTheme.typography.body,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = if (range == StatsRange.All) {
                stringResource(R.string.stats_sessions, share.album.sessions, share.album.pages)
            } else {
                stringResource(R.string.stats_share, ((share.millis * 100) / total.coerceAtLeast(1L)).toInt())
            }
            Text(
                text = "${durationText(share.millis)} · $detail",
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(7.dp))
            FillBar(
                fraction = share.millis.toFloat() / top.coerceAtLeast(1L),
                delayMillis = 120 + (rank - 1).coerceAtMost(10) * 70,
                color = if (rank <= 3) ZeroTheme.colors.accent else ZeroTheme.colors.accent.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun BadgeGrid(badges: List<Badge>) {
    Column(Modifier.padding(horizontal = BlockEdge, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        badges.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEachIndexed { column, badge ->
                    BadgeCard(badge, row * 2 + column, Modifier.weight(1f))
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun BadgeKind.icon(): ImageVector = when (this) {
    BadgeKind.Hours -> MiuixIcons.Symbol.Timer.vector()
    BadgeKind.Streak -> MiuixIcons.Symbol.Rocket.vector()
    BadgeKind.Albums -> MiuixIcons.Symbol.Book.vector()
    BadgeKind.NightOwl -> MiuixIcons.Symbol.Sleep.vector()
    BadgeKind.EarlyBird -> MiuixIcons.Symbol.Alarm.vector()
    BadgeKind.Devotion -> MiuixIcons.Symbol.Starred.vector()
}

private fun BadgeKind.titleRes(): Int = when (this) {
    BadgeKind.Hours -> R.string.badge_hours
    BadgeKind.Streak -> R.string.badge_streak
    BadgeKind.Albums -> R.string.badge_albums
    BadgeKind.NightOwl -> R.string.badge_night
    BadgeKind.EarlyBird -> R.string.badge_early
    BadgeKind.Devotion -> R.string.badge_devotion
}

private fun BadgeKind.descriptionRes(): Int = when (this) {
    BadgeKind.Hours -> R.string.badge_hours_desc
    BadgeKind.Streak -> R.string.badge_streak_desc
    BadgeKind.Albums -> R.string.badge_albums_desc
    BadgeKind.NightOwl -> R.string.badge_night_desc
    BadgeKind.EarlyBird -> R.string.badge_early_desc
    BadgeKind.Devotion -> R.string.badge_devotion_desc
}

@Composable
private fun badgeValue(kind: BadgeKind, value: Long): String = when {
    kind.time -> durationText(value)
    kind == BadgeKind.Streak -> "$value ${stringResource(R.string.stats_days_unit)}"
    else -> stringResource(R.string.stats_count_titles, value.toInt())
}

@Composable
private fun BadgeCard(badge: Badge, index: Int, modifier: Modifier = Modifier) {
    val unlocked = badge.tier > 0
    Card(modifier = modifier, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Medal(badge.kind.icon(), unlocked = unlocked, maxed = badge.maxed)
            Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                Text(
                    text = stringResource(badge.kind.titleRes()),
                    style = ZeroTheme.typography.body,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        badge.maxed -> stringResource(R.string.stats_badge_maxed)
                        unlocked -> stringResource(R.string.stats_badge_level, badge.tier)
                        else -> stringResource(R.string.stats_badge_locked)
                    },
                    style = ZeroTheme.typography.caption,
                    fontWeight = if (unlocked) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (unlocked) ZeroTheme.colors.accent else ZeroTheme.colors.contentMuted,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(badge.kind.descriptionRes()),
            style = ZeroTheme.typography.caption,
            color = ZeroTheme.colors.contentMuted,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        FillBar(
            fraction = badge.fraction,
            delayMillis = 150 + index * 90,
            color = if (unlocked) ZeroTheme.colors.accent else ZeroTheme.colors.contentMuted,
        )
        Spacer(Modifier.height(5.dp))
        val next = badge.next
        Text(
            text = if (next == null) {
                badgeValue(badge.kind, badge.value)
            } else {
                stringResource(R.string.stats_badge_progress, badgeValue(badge.kind, badge.value), badgeValue(badge.kind, next))
            },
            style = ZeroTheme.typography.caption,
            color = ZeroTheme.colors.contentMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Round medal: a tinted disc with a thin rim once unlocked, a full-accent rim when maxed. */
@Composable
private fun Medal(icon: ImageVector, unlocked: Boolean, maxed: Boolean) {
    val accent = ZeroTheme.colors.accent
    val locked = ZeroTheme.colors.outline.copy(alpha = 0.3f)
    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(42.dp)) {
            val stroke = 2.dp.toPx()
            val radius = size.minDimension / 2f - stroke
            drawCircle(if (unlocked) accent.copy(alpha = 0.14f) else locked, radius)
            if (unlocked) {
                drawCircle(accent.copy(alpha = if (maxed) 1f else 0.45f), radius, center, style = Stroke(stroke))
            }
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (unlocked) accent else ZeroTheme.colors.contentMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun currentLocale(): Locale = LocalConfiguration.current.locales[0]
