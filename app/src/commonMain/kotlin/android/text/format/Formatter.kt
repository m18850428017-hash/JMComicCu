package android.text.format

import com.jmcomiccu.platform.AppContext

/** Common replacement for Android Formatter.formatShortFileSize. */
object Formatter {
    fun formatShortFileSize(context: AppContext, bytes: Long): String = formatShortFileSize(bytes)

    fun formatShortFileSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return formatOneDecimal(kb) + " KB"
        val mb = kb / 1024.0
        if (mb < 1024.0) return formatOneDecimal(mb) + " MB"
        val gb = mb / 1024.0
        return formatOneDecimal(gb) + " GB"
    }

    private fun formatOneDecimal(value: Double): String {
        val tenths = (value * 10.0 + 0.5).toLong()
        return "${tenths / 10}.${tenths % 10}"
    }
}
