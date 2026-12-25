package com.jmcomiccu.feature.discover

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.R
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.feature.category.ComicGridPage
import com.jmcomiccu.feature.category.tabsHeader
import com.jmcomiccu.navigation.AppRoute

/** Rankings: category and order filters above a paged comic grid; [category] names a [BrowseCategory]. */
@Composable
fun RankingScreen(category: String, onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val initial = BrowseCategory.entries.firstOrNull { it.name == category } ?: BrowseCategory.All
    val viewModel = appViewModel(key = "ranking:${initial.name}") { DiscoverViewModel(comics, initial) }
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val list by viewModel.list.collectAsStateWithLifecycle()
    val categories = BrowseCategory.entries.map { stringResource(it.labelRes) }
    val orders = BrowseOrder.entries.map { stringResource(it.labelRes) }
    ComicGridPage(
        title = if (initial == BrowseCategory.All) stringResource(R.string.ranking_title) else stringResource(initial.labelRes),
        state = list,
        onBack = onBack,
        onOpen = { onNavigate(AppRoute.AlbumDetail(it.id)) },
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
    ) {
        tabsHeader("categories", categories, filter.first.ordinal) { viewModel.select(category = BrowseCategory.entries[it]) }
        tabsHeader("orders", orders, filter.second.ordinal) { viewModel.select(order = BrowseOrder.entries[it]) }
    }
}
