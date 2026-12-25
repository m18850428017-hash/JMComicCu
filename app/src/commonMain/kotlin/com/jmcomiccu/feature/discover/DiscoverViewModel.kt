package com.jmcomiccu.feature.discover

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicPager
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.PagedState
import io.kazusa.jmcomic.core.protocol.JmxMagicConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Category filter of the browse tab. */
enum class BrowseCategory(@StringRes val labelRes: Int, val value: String) {
    All(R.string.category_all, JmxMagicConstants.CATEGORY_ALL),
    Doujin(R.string.category_doujin, JmxMagicConstants.CATEGORY_DOUJIN),
    Single(R.string.category_single, JmxMagicConstants.CATEGORY_SINGLE),
    Short(R.string.category_short, JmxMagicConstants.CATEGORY_SHORT),
    Hanman(R.string.category_hanman, JmxMagicConstants.CATEGORY_HANMAN),
    Meiman(R.string.category_meiman, JmxMagicConstants.CATEGORY_MEIMAN),
    Cosplay(R.string.category_cosplay, JmxMagicConstants.CATEGORY_DOUJIN_COSPLAY),
    ThreeD(R.string.category_3d, JmxMagicConstants.CATEGORY_3D),
    Another(R.string.category_another, JmxMagicConstants.CATEGORY_ANOTHER),
}

/** Sort order and time range of the browse tab. */
enum class BrowseOrder(@StringRes val labelRes: Int, val order: String, val time: String) {
    Latest(R.string.order_latest, JmxMagicConstants.ORDER_BY_LATEST, JmxMagicConstants.TIME_ALL),
    Week(R.string.order_week, JmxMagicConstants.ORDER_BY_VIEW, JmxMagicConstants.TIME_WEEK),
    Month(R.string.order_month, JmxMagicConstants.ORDER_BY_VIEW, JmxMagicConstants.TIME_MONTH),
    Views(R.string.order_views, JmxMagicConstants.ORDER_BY_VIEW, JmxMagicConstants.TIME_ALL),
    Likes(R.string.order_likes, JmxMagicConstants.ORDER_BY_LIKE, JmxMagicConstants.TIME_ALL),
    Pictures(R.string.order_pictures, JmxMagicConstants.ORDER_BY_PICTURE, JmxMagicConstants.TIME_ALL),
}

/** Paged ranking for the selected category and order. */
class DiscoverViewModel(private val comics: ComicSource, initial: BrowseCategory = BrowseCategory.All) : ViewModel() {
    private val selection = MutableStateFlow(initial to if (initial == BrowseCategory.All) BrowseOrder.Week else BrowseOrder.Latest)
    private val pager = ComicPager(viewModelScope) { page ->
        val (category, order) = selection.value
        comics.browse(category = category.value, order = order.order, time = order.time, page = page)
    }

    val filter: StateFlow<Pair<BrowseCategory, BrowseOrder>> = selection.asStateFlow()
    val list: StateFlow<PagedState> = pager.state

    init {
        pager.refresh()
    }

    fun select(category: BrowseCategory = selection.value.first, order: BrowseOrder = selection.value.second) {
        if (selection.value == category to order) return
        selection.value = category to order
        pager.refresh(clear = true)
    }

    fun refresh() = pager.refresh(pull = true)
    fun loadMore() = pager.loadMore()
    fun retry() = pager.retry()
}
