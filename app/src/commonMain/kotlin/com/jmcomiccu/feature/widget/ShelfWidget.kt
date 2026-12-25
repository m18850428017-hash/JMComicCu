package com.jmcomiccu.feature.widget

import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.widget.RemoteViews
import com.jmcomiccu.MainActivity
import com.jmcomiccu.R
import com.jmcomiccu.core.bookshelfStore
import com.jmcomiccu.data.shelf.Bookshelf
import com.jmcomiccu.data.shelf.BookshelfRepository

/** Content of the shelf widget. */
data class ShelfWidgetSummary(
    /** Albums with new chapters. */
    val updated: Int,
    /** Albums on the shelf. */
    val total: Int,
    /** Titles with their new chapter counts, most recent update first. */
    val lines: List<Pair<String, Int>>,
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

/** Home screen widget with the bookshelf albums that have new chapters. */
class ShelfWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val summary = shelfWidgetSummary(BookshelfRepository.decode(bookshelfStore(context).read()))
        ids.forEach { manager.updateAppWidget(it, ShelfWidget.views(context, summary)) }
    }
}

/** Rendering and pinning of [ShelfWidgetProvider]. */
object ShelfWidget {
    /** Intent extra naming the page to open. */
    const val ExtraOpen = "com.jmcomiccu.extra.OPEN"

    /** [ExtraOpen] value of the bookshelf. */
    const val OpenShelf = "shelf"

    /** Redraws every placed widget with [summary]. */
    fun update(context: Context, summary: ShelfWidgetSummary) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, ShelfWidgetProvider::class.java))
        if (ids.isEmpty()) return
        val views = views(context, summary)
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    /** Asks the launcher to place the widget; false when the launcher does not take the request. */
    fun requestPin(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        if (!manager.isRequestPinAppWidgetSupported) return false
        return manager.requestPinAppWidget(ComponentName(context, ShelfWidgetProvider::class.java), null, null)
    }

    internal fun views(context: Context, summary: ShelfWidgetSummary): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_shelf)
        val resources = context.resources
        views.setTextViewText(R.id.widget_count, summary.updated.toString())
        views.setTextViewText(
            R.id.widget_headline,
            when {
                summary.total == 0 -> resources.getString(R.string.widget_empty)
                summary.updated == 0 -> resources.getString(R.string.widget_no_updates)
                else -> resources.getString(R.string.widget_updates, summary.updated)
            },
        )
        val lineIds = listOf(R.id.widget_line1, R.id.widget_line2, R.id.widget_line3)
        lineIds.forEachIndexed { index, id ->
            val line = summary.lines.getOrNull(index)
            views.setTextViewText(id, line?.let { (title, count) -> resources.getString(R.string.widget_line, count, title) } ?: "")
        }
        views.setTextViewText(
            R.id.widget_footer,
            if (summary.checkedAt > 0) {
                resources.getString(
                    R.string.widget_checked,
                    DateUtils.getRelativeTimeSpanString(summary.checkedAt, platformCurrentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
                )
            } else {
                resources.getString(R.string.widget_open_hint)
            },
        )
        val open = Intent(context, MainActivity::class.java)
            .putExtra(ExtraOpen, OpenShelf)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        views.setOnClickPendingIntent(
            android.R.id.background,
            PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
        )
        return views
    }
}

private const val WidgetLines = 3
