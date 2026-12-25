package com.jmcomiccu.feature.explore

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.Creator
import com.jmcomiccu.comic.CreatorWorkCard
import com.jmcomiccu.comic.ExploreSource
import com.jmcomiccu.comic.ListPager
import com.jmcomiccu.comic.ListState
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.SearchField
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Creators and creator works with a shared search query. */
class CreatorsViewModel(explore: ExploreSource) : MessageViewModel() {
    private val mutableTab = MutableStateFlow(0)
    private val mutableQuery = MutableStateFlow("")
    private val authors = ListPager(viewModelScope, Creator::id) { page -> explore.creators(page, mutableQuery.value) }
    private val works = ListPager(viewModelScope, CreatorWorkCard::id) { page -> explore.creatorWorks(page, mutableQuery.value) }

    val tab: StateFlow<Int> = mutableTab.asStateFlow()
    val query: StateFlow<String> = mutableQuery.asStateFlow()
    val authorList: StateFlow<ListState<Creator>> = authors.state
    val workList: StateFlow<ListState<CreatorWorkCard>> = works.state

    init {
        authors.refresh()
    }

    fun selectTab(index: Int) {
        if (index == mutableTab.value) return
        mutableTab.value = index
        val pager = if (index == 0) authors.state else works.state
        if (pager.value.items.isEmpty() && !pager.value.loading) refreshCurrent()
    }

    fun search(query: String) {
        mutableQuery.value = query
        refreshCurrent()
        if (mutableTab.value == 0) works.refresh(clear = true) else authors.refresh(clear = true)
    }

    fun loadMore() = if (mutableTab.value == 0) authors.loadMore() else works.loadMore()
    fun retry() = if (mutableTab.value == 0) authors.retry() else works.retry()

    private fun refreshCurrent() = if (mutableTab.value == 0) authors.refresh(clear = true) else works.refresh(clear = true)
}

/** Creator directory with author and work tabs. */
@Composable
fun CreatorsScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel { CreatorsViewModel(explore) }
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val authors by viewModel.authorList.collectAsStateWithLifecycle()
    val works by viewModel.workList.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val search = rememberTextFieldState(query)
    ListLoadMoreEffect(listState, viewModel::loadMore)
    ZeroPageFrame(
        title = stringResource(R.string.creators_title),
        onBack = onBack,
        topBarBottom = {
            SearchField(
                state = search,
                placeholder = stringResource(R.string.creators_search),
                onSearch = viewModel::search,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        },
    ) { padding ->
        LazyColumn(state = listState, contentPadding = listPadding(padding)) {
            item(key = "tabs") {
                TabRow(
                    tabs = listOf(stringResource(R.string.creators_tab_authors), stringResource(R.string.creators_tab_works)),
                    selectedTabIndex = tab,
                    onTabSelected = viewModel::selectTab,
                    modifier = Modifier.padding(vertical = 6.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                )
            }
            if (tab == 0) {
                pagedItems(authors, key = { "a:${it.id}" }, onRetry = viewModel::retry) { creator ->
                    MediaRow(
                        title = creator.name,
                        imageUrl = creator.avatarUrl ?: creator.coverUrl,
                        imageRatio = 1f,
                        imageWidth = 56.dp,
                        subtitle = creator.updated,
                        onClick = { onNavigate(AppRoute.CreatorAuthor(creator.id, creator.name)) },
                    )
                }
            } else {
                pagedItems(works, key = { "w:${it.id}" }, onRetry = viewModel::retry) { work ->
                    WorkRow(work, onClick = { onNavigate(AppRoute.CreatorWork(work.id, work.title)) })
                }
            }
        }
    }
}

@Composable
private fun WorkRow(work: CreatorWorkCard, onClick: () -> Unit) {
    MediaRow(title = work.title, imageUrl = work.imageUrl, subtitle = work.author, onClick = onClick)
}

/** Works of one creator. */
@Composable
fun CreatorAuthorScreen(authorId: String, name: String, onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel(key = "creator:$authorId") { LoadViewModel { explore.authorWorks(authorId) } }
    val state by viewModel.state.collectAsStateWithLifecycle()
    ZeroPageFrame(title = name.ifBlank { stringResource(R.string.creators_title) }, onBack = onBack) { padding ->
        LoadableContent(state, padding, onRetry = { viewModel.reload() }) { works ->
            LazyColumn(contentPadding = listPadding(padding)) {
                items(works, key = { it.id }) { work ->
                    WorkRow(work, onClick = { onNavigate(AppRoute.CreatorWork(work.id, work.title)) })
                }
                item(key = "footer") {
                    ListFooter(loading = false, error = null, endReached = true, empty = works.isEmpty(), onRetry = {})
                }
            }
        }
    }
}

/** One creator work: text, images and related works. */
@Composable
fun CreatorWorkScreen(workId: String, title: String, onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel(key = "creator-work:$workId") { LoadViewModel { explore.creatorWork(workId) } }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val loadedTitle = (state as? Loadable.Ready)?.value?.title
    ZeroPageFrame(title = loadedTitle ?: title, onBack = onBack) { padding ->
        LoadableContent(state, padding, onRetry = { viewModel.reload() }) { work ->
            LazyColumn(contentPadding = listPadding(padding)) {
                if (work.text.isNotBlank()) {
                    item(key = "text") {
                        Text(
                            text = work.text,
                            style = ZeroTheme.typography.body,
                            modifier = Modifier.padding(horizontal = TextEdge, vertical = 8.dp),
                        )
                    }
                }
                items(work.images, key = { "img:$it" }) { url ->
                    RemoteImage(
                        url = url,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp)),
                    )
                }
                if (work.related.isNotEmpty()) {
                    item(key = "related-title") { SectionTitle(stringResource(R.string.related_works)) }
                    items(work.related, key = { "rel:${it.id}" }) { related ->
                        WorkRow(related, onClick = { onNavigate(AppRoute.CreatorWork(related.id, related.title)) })
                    }
                }
            }
        }
    }
}
