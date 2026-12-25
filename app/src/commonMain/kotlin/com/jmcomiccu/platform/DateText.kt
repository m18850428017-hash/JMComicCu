package com.jmcomiccu.platform

import com.zeroui.kit.AppLanguage
import com.zeroui.kit.LanguageState
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

private val WeekdayShortEn = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val WeekdayShortZh = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val WeekdayShortRu = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
private val WeekdayNarrowEn = listOf("M", "T", "W", "T", "F", "S", "S")
private val WeekdayNarrowZh = listOf("一", "二", "三", "四", "五", "六", "日")
private val WeekdayNarrowRu = listOf("П", "В", "С", "Ч", "П", "С", "В")
private val MonthShortEn = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val MonthShortZh = listOf("1月", "2月", "3月", "4月", "5月", "6月", "7月", "8月", "9月", "10月", "11月", "12月")
private val MonthShortRu = listOf("янв.", "февр.", "мар.", "апр.", "мая", "июн.", "июл.", "авг.", "сент.", "окт.", "нояб.", "дек.")

fun weekdayShort(day: DayOfWeek): String {
    val index = day.ordinal
    return when (LanguageState.current) {
        AppLanguage.Zh -> WeekdayShortZh[index]
        AppLanguage.Ru -> WeekdayShortRu[index]
        AppLanguage.En -> WeekdayShortEn[index]
    }
}

fun weekdayNarrow(day: DayOfWeek): String {
    val index = day.ordinal
    return when (LanguageState.current) {
        AppLanguage.Zh -> WeekdayNarrowZh[index]
        AppLanguage.Ru -> WeekdayNarrowRu[index]
        AppLanguage.En -> WeekdayNarrowEn[index]
    }
}

fun monthShort(monthNumber: Int): String {
    val index = (monthNumber - 1).coerceIn(0, 11)
    return when (LanguageState.current) {
        AppLanguage.Zh -> MonthShortZh[index]
        AppLanguage.Ru -> MonthShortRu[index]
        AppLanguage.En -> MonthShortEn[index]
    }
}

fun formatMediumDate(date: LocalDate): String = when (LanguageState.current) {
    AppLanguage.Zh -> "${date.year}年${date.monthNumber}月${date.dayOfMonth}日"
    AppLanguage.Ru -> "${date.dayOfMonth} ${monthShort(date.monthNumber)} ${date.year} г."
    AppLanguage.En -> "${monthShort(date.monthNumber)} ${date.dayOfMonth}, ${date.year}"
}

fun epochSecondsToDate(seconds: Long): String =
    Instant.fromEpochSeconds(seconds).toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()

fun currentLocalTime(): LocalTime =
    Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).time
