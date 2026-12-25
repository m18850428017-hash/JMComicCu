package com.jmcomiccu.data.stats

/**
 * Active reading time of one reader screen. Time counts while the screen is resumed and for at most
 * [idleLimitMillis] after the last activity; a gap longer than that is left out.
 */
class ReadingClock(
    private val idleLimitMillis: Long = DefaultIdleLimitMillis,
    private val now: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
) {
    private var resumed = false
    private var mark = 0L
    private var lastActivity = 0L
    private var pending = 0L

    val running: Boolean get() = resumed

    fun resume() {
        if (resumed) return
        val time = now()
        resumed = true
        mark = time
        lastActivity = time
    }

    fun pause() {
        settle(now())
        resumed = false
    }

    /** Records a touch, a page turn or an automatic scroll step. */
    fun activity() {
        if (!resumed) return
        val time = now()
        settle(time)
        mark = maxOf(mark, time)
        lastActivity = time
    }

    /** Active time since the previous call. */
    fun drain(): Long {
        settle(now())
        return pending.also { pending = 0L }
    }

    private fun settle(time: Long) {
        if (!resumed) return
        val end = minOf(time, lastActivity + idleLimitMillis)
        if (end > mark) {
            pending += end - mark
            mark = end
        }
    }

    companion object {
        const val DefaultIdleLimitMillis = 2 * 60_000L
    }
}
