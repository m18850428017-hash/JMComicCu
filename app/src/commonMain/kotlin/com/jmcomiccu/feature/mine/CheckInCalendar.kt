package com.jmcomiccu.feature.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.comic.DailyDay
import com.jmcomiccu.data.CheckInState
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.Text
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import com.jmcomiccu.platform.weekdayNarrow

/** Month calendar of the check-in event; unsigned past days can be made up. */
@Composable
internal fun CheckInCalendarSheet(
    state: CheckInState,
    today: LocalDate,
    makeUpDate: (DailyDay) -> LocalDate?,
    onMakeUp: (DailyDay) -> Unit,
    onDismiss: () -> Unit,
) {
    val info = state.info
    var confirm by remember { mutableStateOf<DailyDay?>(null) }
    ManagedBottomSheet(onDismiss = onDismiss, title = stringResource(R.string.checkin_calendar)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val title = listOfNotNull(
                info?.eventName?.ifBlank { null },
                stringResource(R.string.checkin_month, today.year, today.month.ordinal + 1),
            ).joinToString(" · ")
            Text(text = title, style = ZeroTheme.typography.label, fontWeight = FontWeight.Medium)
            val signed = info?.days.orEmpty().count { it.signed }
            Text(
                text = stringResource(R.string.checkin_signed_days, signed),
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
            )
            WeekHeader()
            val byDay = info?.days.orEmpty().mapNotNull { day -> day.dayOfMonth?.let { it to day } }.toMap()
            val first = LocalDate(today.year, today.month, 1)
            val lead = first.dayOfWeek.ordinal
            val cells = List(lead) { null } + (1..daysInMonth(today)).toList()
            cells.chunked(7).forEach { week ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    week.forEach { number ->
                        Box(modifier = Modifier.weight(1f).aspectRatio(1f).padding(3.dp), contentAlignment = Alignment.Center) {
                            if (number != null) {
                                val day = byDay[number]
                                DayCell(
                                    number = number,
                                    day = day,
                                    today = number == today.day,
                                    canMakeUp = day != null && makeUpDate(day) != null,
                                    onClick = { day?.let { confirm = it } },
                                )
                            }
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = state.message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.checkin_makeup_hint),
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                    modifier = Modifier.weight(1f),
                )
                if (state.busy || state.loading) LoadingIndicator()
            }
            Spacer(Modifier.height(20.dp))
        }
    }
    confirm?.let { day ->
        val date = makeUpDate(day)
        if (date == null) {
            confirm = null
        } else {
            ConfirmDialog(
                title = stringResource(R.string.checkin_makeup),
                message = stringResource(R.string.checkin_makeup_message, date.month.ordinal + 1, date.day),
                onDismiss = { confirm = null },
                onConfirm = {
                    confirm = null
                    onMakeUp(day)
                },
            )
        }
    }
}

@Composable
private fun WeekHeader() {
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        DayOfWeek.entries.forEach { weekday ->
            Text(
                text = weekdayNarrow(weekday),
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DayCell(number: Int, day: DailyDay?, today: Boolean, canMakeUp: Boolean, onClick: () -> Unit) {
    val signed = day?.signed == true
    val background = when {
        signed -> Modifier.background(ZeroTheme.colors.accent)
        canMakeUp -> Modifier.border(1.5.dp, ZeroTheme.colors.accent.copy(alpha = 0.6f), CircleShape)
        today -> Modifier.border(1.5.dp, ZeroTheme.colors.content, CircleShape)
        else -> Modifier
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(CircleShape)
            .then(background)
            .then(if (canMakeUp) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = number.toString(),
                style = ZeroTheme.typography.label,
                fontWeight = if (today) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    signed -> ZeroTheme.colors.onAccent
                    day == null -> ZeroTheme.colors.contentMuted.copy(alpha = 0.5f)
                    else -> ZeroTheme.colors.content
                },
            )
            if (day?.bonus == true) {
                Text(
                    text = "★",
                    style = ZeroTheme.typography.caption,
                    color = if (signed) ZeroTheme.colors.onAccent else ZeroTheme.colors.accent,
                )
            }
        }
    }
}

private fun daysInMonth(date: LocalDate): Int {
    val month = date.month.ordinal + 1
    return when (month) {
        2 -> if ((date.year % 4 == 0 && date.year % 100 != 0) || date.year % 400 == 0) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
}
