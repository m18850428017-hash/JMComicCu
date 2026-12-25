package android.text.format

import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.zeroui.kit.AppLanguage
import com.zeroui.kit.LanguageState
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Common replacement for the Android DateUtils methods used by the app. */
object DateUtils {
    const val MINUTE_IN_MILLIS: Long = 60_000L
    const val FORMAT_SHOW_DATE: Int = 0x10
    const val FORMAT_SHOW_TIME: Int = 0x20
    const val FORMAT_SHOW_YEAR: Int = 0x40

    fun getRelativeTimeSpanString(time: Long, now: Long, minResolution: Long): String {
        val diff = (now - time).coerceAtLeast(0L)
        val minutes = diff / MINUTE_IN_MILLIS
        val hours = minutes / 60
        val days = hours / 24
        val language = LanguageState.current
        return when {
            minutes < 1 -> when (language) {
                AppLanguage.Zh -> "刚刚"
                AppLanguage.Ru -> "только что"
                else -> "just now"
            }
            minutes < 60 -> when (language) {
                AppLanguage.Zh -> "$minutes 分钟前"
                AppLanguage.Ru -> "$minutes мин назад"
                else -> if (minutes == 1L) "1 minute ago" else "$minutes minutes ago"
            }
            hours < 24 -> when (language) {
                AppLanguage.Zh -> "$hours 小时前"
                AppLanguage.Ru -> "$hours ч назад"
                else -> if (hours == 1L) "1 hour ago" else "$hours hours ago"
            }
            days < 7 -> when (language) {
                AppLanguage.Zh -> "$days 天前"
                AppLanguage.Ru -> "$days дн назад"
                else -> if (days == 1L) "1 day ago" else "$days days ago"
            }
            else -> formatLocalDate(time)
        }
    }

    fun formatDateTime(context: AppContext, millis: Long, flags: Int): String = formatLocalDateTime(millis)

    fun formatLocalDate(millis: Long): String {
        val date = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault()).date
        return buildString {
            append(date.year.toString().padStart(4, '0')).append('-')
            append((date.month.ordinal + 1).toString().padStart(2, '0')).append('-')
            append(date.day.toString().padStart(2, '0'))
        }
    }

    fun formatLocalDateTime(millis: Long): String {
        val time = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault())
        return buildString {
            append(time.year.toString().padStart(4, '0')).append('-')
            append((time.month.ordinal + 1).toString().padStart(2, '0')).append('-')
            append(time.day.toString().padStart(2, '0')).append(' ')
            append(time.hour.toString().padStart(2, '0')).append(':')
            append(time.minute.toString().padStart(2, '0'))
        }
    }

    fun now(): Long = platformCurrentTimeMillis()
}
