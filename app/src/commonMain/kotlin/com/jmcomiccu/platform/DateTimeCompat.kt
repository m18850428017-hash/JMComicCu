package com.jmcomiccu.platform

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/** Current local date. */
fun todayLocalDate(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())
