package io.kazusa.jmcomic.core.download

import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime

import io.kazusa.jmcomic.core.result.JmxError

/** One budget is shared by failover and retry; no outer page-level retry multiplier. */
internal object DownloadRetry {
    fun transient(error: JmxError): Boolean = error.retryable && when (error) {
        is JmxError.Network -> generateSequence(error.cause) { it.cause }.take(12)
            .none { cause ->
                val name = cause::class.simpleName.orEmpty()
                name.contains("SSLHandshake", ignoreCase = true) ||
                    name.contains("SSLPeerUnverified", ignoreCase = true) ||
                    name.contains("SSLException", ignoreCase = true)
            }
        is JmxError.Http -> error.code in setOf(408, 429, 500, 502, 503, 504) &&
            (error.retryAfterMillis ?: 0L) <= 5_000L
        else -> false
    }

    fun delayMillis(error: JmxError, attempt: Int): Long =
        (error as? JmxError.Http)?.retryAfterMillis?.coerceAtLeast(0L)
            ?: (250L shl (attempt - 1).coerceIn(0, 3))

    fun retryAfter(value: String?, nowMillis: Long = platformCurrentTimeMillis()): Long? {
        val raw = value?.trim() ?: return null
        raw.toLongOrNull()?.let { return it.coerceIn(0L, Long.MAX_VALUE / 1_000L) * 1_000L }
        // Too-large numeric values must stop retries, not overflow into an immediate retry.
        if (raw.isNotEmpty() && raw.all(Char::isDigit)) return Long.MAX_VALUE
        val parsed = parseRfc1123Millis(raw) ?: return null
        return (parsed - nowMillis).coerceAtLeast(0L)
    }
}

private val MonthNames = listOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
)

private fun parseRfc1123Millis(raw: String): Long? {
    // e.g. "Sun, 06 Nov 1994 08:49:37 GMT"
    val parts = raw.replace(',', ' ').trim().split(Regex("\\s+"))
    if (parts.size < 5) return null
    val offset = if (parts.size >= 6) 1 else 0
    val day = parts.getOrNull(offset)?.toIntOrNull() ?: return null
    val month = MonthNames.indexOfFirst { it.equals(parts.getOrNull(offset + 1), ignoreCase = true) }
    if (month < 0) return null
    val year = parts.getOrNull(offset + 2)?.toIntOrNull() ?: return null
    val time = parts.getOrNull(offset + 3)?.split(':') ?: return null
    if (time.size < 3) return null
    val hour = time[0].toIntOrNull() ?: return null
    val minute = time[1].toIntOrNull() ?: return null
    val second = time[2].toIntOrNull() ?: return null
    val days = daysFromCivil(year, month + 1, day)
    return days * 86_400_000L + hour * 3_600_000L + minute * 60_000L + second * 1_000L
}

/** Days since 1970-01-01 for a proleptic Gregorian date. */
private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
    val y = if (month <= 2) year - 1 else year
    val era = (if (y >= 0) y else y - 399) / 400
    val yoe = y - era * 400
    val m = month
    val doy = (153 * (if (m > 2) m - 3 else m + 9) + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146_097L + doe - 719_468L
}

/** Storage failures are not network failures, even if an output stream throws IOException. */
class DownloadSinkException(cause: Exception) : Exception("下载文件写入失败", cause)
