package com.jmcomiccu.feature.widget

import com.jmcomiccu.data.shelf.Bookshelf
import com.jmcomiccu.data.shelf.BookshelfRepository
import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.AppEnvironment
import com.jmcomiccu.platform.createWidgetPrefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Content of the shelf widget. */
@Serializable
data class ShelfWidgetSummary(
    /** Albums with new chapters. */
    val updated: Int,
    /** Albums on the shelf. */
    val total: Int,
    /** Titles with their new chapter counts, most recent update first. */
    val lines: List<Pair<String, Int>> = emptyList(),
    /** Time of the last update check; 0 when never checked. */
    val checkedAt: Long,
)

/** Summary of [shelf] with at most [limit] titles. */
fun shelfWidgetSummary(shelf: Bookshelf, limit: Int = WidgetLines): ShelfWidgetSummary {
    val updated = shelf.albums.filter { it.newChapters > 0 }.sortedByDescending { it.updatedAt }
    return ShelfWidgetSummary(
        updated = updated.size,
        total = shelf.albums.size,
        lines = updated.take(limit).map { it.title to it.newChapters },
        checkedAt = shelf.checkedAt,
    )
}

/** Bridge to the native WidgetKit extension; the summary is shared through the app group defaults. */
object ShelfWidget {
    /** Intent extra naming the page to open. */
    const val ExtraOpen = "com.jmcomiccu.extra.OPEN"

    /** [ExtraOpen] value of the bookshelf. */
    const val OpenShelf = "shelf"

    private const val SummaryKey = "shelf_widget_summary"

    /** Redraws every placed widget with [summary]. */
    fun update(context: AppContext, summary: ShelfWidgetSummary) {
        val prefs = createWidgetPrefs()
        prefs.putString(SummaryKey, Json.encodeToString(summary))
        AppEnvironment.notifyWidgets()
    }

    /** Pinning a widget is not supported on iOS; the user adds it from the home screen gallery. */
    fun requestPin(context: AppContext): Boolean = false

    /** Reads the latest summary (used by tests and the app's preview). */
    fun readSummary(): ShelfWidgetSummary? {
        val raw = createWidgetPrefs().getString(SummaryKey) ?: return null
        return runCatching { Json.decodeFromString<ShelfWidgetSummary>(raw) }.getOrNull()
    }
}

private const val WidgetLines = 3
