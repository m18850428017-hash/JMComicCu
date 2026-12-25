package com.jmcomiccu.feature.search

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.ComicPager
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.ExploreSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.PagedState
import io.kazusa.jmcomic.core.protocol.JmxMagicConstants
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Sort order of search results. */
enum class SearchOrder(@StringRes val labelRes: Int, val value: String) {
    Latest(R.string.order_latest, JmxMagicConstants.ORDER_BY_LATEST),
    Views(R.string.order_views, JmxMagicConstants.ORDER_BY_VIEW),
    Likes(R.string.order_likes, JmxMagicConstants.ORDER_BY_LIKE),
    Pictures(R.string.order_pictures, JmxMagicConstants.ORDER_BY_PICTURE),
}

/** Time range of the chart shown before searching. */
enum class ChartPeriod(@StringRes val labelRes: Int, val time: String) {
    Week(R.string.order_week, JmxMagicConstants.TIME_WEEK),
    Month(R.string.order_month, JmxMagicConstants.TIME_MONTH),
}

/** Submitted query and order of the search page; an empty query shows the suggestions. */
data class SearchRequest(val query: String = "", val order: SearchOrder = SearchOrder.Latest)

/** Most viewed albums of one period. */
@Immutable
data class SearchChart(
    val period: ChartPeriod = ChartPeriod.Week,
    val comics: List<ComicCard> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

/** Paged search results, plus hot tags and a chart for the empty page. */
class SearchViewModel(
    private val comics: ComicSource,
    private val explore: ExploreSource,
    initialQuery: String,
) : ViewModel() {
    private val request = MutableStateFlow(SearchRequest())
    private val pager = ComicPager(viewModelScope) { page ->
        val current = request.value
        comics.search(query = current.query, order = current.order.value, page = page)
    }
    private val mutableChart = MutableStateFlow(SearchChart())
    private val mutableHotTags = MutableStateFlow<List<String>>(emptyList())
    private var chartJob: Job? = null

    val submitted: StateFlow<SearchRequest> = request.asStateFlow()
    val results: StateFlow<PagedState> = pager.state
    val chart: StateFlow<SearchChart> = mutableChart.asStateFlow()
    val hotTags: StateFlow<List<String>> = mutableHotTags.asStateFlow()

    init {
        if (initialQuery.isNotBlank()) {
            submit(initialQuery)
        } else {
            loadChart(ChartPeriod.Week)
            viewModelScope.launch { (explore.hotTags() as? Outcome.Ok)?.let { mutableHotTags.value = it.value } }
        }
    }

    /** Starts a search for [query]. */
    fun submit(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        request.value = request.value.copy(query = trimmed)
        pager.refresh(clear = true)
    }

    /** Changes the order and searches again. */
    fun setOrder(order: SearchOrder) {
        if (request.value.order == order) return
        request.value = request.value.copy(order = order)
        if (request.value.query.isNotEmpty()) pager.refresh(clear = true)
    }

    /** Loads the chart of [period]. */
    fun loadChart(period: ChartPeriod) {
        chartJob?.cancel()
        mutableChart.update { SearchChart(period = period, comics = if (it.period == period) it.comics else emptyList()) }
        chartJob = viewModelScope.launch {
            val outcome = comics.browse(JmxMagicConstants.CATEGORY_ALL, JmxMagicConstants.ORDER_BY_VIEW, period.time, 1)
            mutableChart.update { current ->
                when (outcome) {
                    is Outcome.Ok -> current.copy(comics = outcome.value.comics.take(ChartSize), loading = false, error = null)
                    is Outcome.Err -> current.copy(loading = false, error = outcome.message)
                }
            }
        }
    }

    fun loadMore() = pager.loadMore()
    fun retry() = pager.retry()

    private companion object {
        const val ChartSize = 10
    }
}
