package com.jmcomiccu.feature.category

import kotlinx.datetime.isoDayNumber

import androidx.compose.ui.layout.layout
import com.jmcomiccu.feature.comic.ListLoading
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.ComicPage
import com.jmcomiccu.comic.ComicPager
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.ExploreSource
import com.jmcomiccu.comic.HomeSection
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.PagedState
import com.jmcomiccu.comic.WeekMenu
import com.jmcomiccu.comic.isEventSection
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.jmcomiccu.core.windowWidth
import com.jmcomiccu.feature.main.MainTab
import com.jmcomiccu.feature.main.ScrollToTopEffect
import com.jmcomiccu.feature.main.TabScrollRequests
import com.jmcomiccu.feature.comic.GridEdge
import com.jmcomiccu.feature.comic.ComicGridCells
import com.jmcomiccu.feature.comic.ComicRowTile
import com.jmcomiccu.feature.comic.ComicTile
import com.jmcomiccu.feature.comic.ComicTileSkeleton
import com.jmcomiccu.feature.comic.LoadMoreEffect
import com.jmcomiccu.feature.comic.SkeletonScope
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.TagFlow
import com.jmcomiccu.feature.comic.errorText
import com.jmcomiccu.feature.comic.pagedComics
import com.jmcomiccu.feature.discover.BrowseCategory
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.Scaffold
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TopAppBar
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.components.rememberTopBarScrollBehavior
import com.zeroui.kit.glass.BlurredTopBar
import com.zeroui.kit.glass.rememberTopBarBackdrop
import com.zeroui.kit.glass.topBarBlurSource
import com.zeroui.kit.glass.topBarColor
import com.zeroui.kit.theme.ZeroTheme
import io.kazusa.jmcomic.core.protocol.JmxMagicConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.DailySelection
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Read
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Schedule
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.TopDownloads
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.Weeks

/** Entry of the category hub. */
private data class HubEntry(val labelRes: Int, val icon: @Composable () -> ImageVector, val route: AppRoute)

private val HubEntries = listOf(
    HubEntry(R.string.ranking_title, { MiuixIcons.Symbol.TopDownloads.vector() }, AppRoute.Ranking()),
    HubEntry(R.string.week_title, { MiuixIcons.Symbol.Weeks.vector() }, AppRoute.WeekPicks),
    HubEntry(R.string.serials_title, { MiuixIcons.Symbol.Schedule.vector() }, AppRoute.Serials),
    HubEntry(R.string.latest_title, { MiuixIcons.Symbol.Update.vector() }, AppRoute.Latest),
    HubEntry(R.string.featured_title, { MiuixIcons.Symbol.DailySelection.vector() }, AppRoute.Featured),
    HubEntry(R.string.random_title, { MiuixIcons.Symbol.Refresh.vector() }, AppRoute.RandomPicks),
    HubEntry(R.string.creators_title, { MiuixIcons.Symbol.Community.vector() }, AppRoute.Creators),
    HubEntry(R.string.novels_title, { MiuixIcons.Symbol.Read.vector() }, AppRoute.Novels),
    HubEntry(R.string.articles_title, { MiuixIcons.Symbol.Document.vector() }, AppRoute.Articles),
)

/** Outer margin of the hub's rows and tiles. */
private val HubEdge = 12.dp
private val RowTileWidth = 112.dp
private val PillShape = RoundedCornerShape(50)
private val TileShape = RoundedCornerShape(14.dp)
private const val RowSize = 12

/** Covers of one hub row. */
@Immutable
data class CoverRow(val comics: List<ComicCard> = emptyList(), val loading: Boolean = true, val error: String? = null)

/** Weekly chart, newest albums and hot tags shown on the category hub. */
class CategoryHubViewModel(private val comics: ComicSource, private val explore: ExploreSource) : ViewModel() {
    private val mutableWeekly = MutableStateFlow(CoverRow())
    private val mutableLatest = MutableStateFlow(CoverRow())
    private val mutableTags = MutableStateFlow<List<String>>(emptyList())

    val weekly: StateFlow<CoverRow> = mutableWeekly.asStateFlow()
    val latest: StateFlow<CoverRow> = mutableLatest.asStateFlow()
    val tags: StateFlow<List<String>> = mutableTags.asStateFlow()

    init {
        loadWeekly()
        loadLatest()
        viewModelScope.launch { (explore.hotTags() as? Outcome.Ok)?.let { mutableTags.value = it.value } }
    }

    fun loadWeekly() = load(mutableWeekly) {
        comics.browse(JmxMagicConstants.CATEGORY_ALL, JmxMagicConstants.ORDER_BY_VIEW, JmxMagicConstants.TIME_WEEK, 1)
    }

    fun loadLatest() = load(mutableLatest) { explore.latest(1) }

    private fun load(target: MutableStateFlow<CoverRow>, fetch: suspend () -> Outcome<ComicPage>) {
        target.value = target.value.copy(loading = true, error = null)
        viewModelScope.launch {
            target.value = when (val outcome = fetch()) {
                is Outcome.Ok -> CoverRow(outcome.value.comics.take(RowSize), loading = false)
                is Outcome.Err -> CoverRow(target.value.comics, loading = false, error = outcome.message)
            }
        }
    }
}

/** Category tab: shortcuts, the weekly chart, newest albums, album categories and hot tags. */
@Composable
fun CategoryScreen(bottomPadding: Dp, onNavigate: (AppRoute) -> Unit) {
    val hub = appViewModel { CategoryHubViewModel(comics, explore) }
    val weekly by hub.weekly.collectAsStateWithLifecycle()
    val latest by hub.latest.collectAsStateWithLifecycle()
    val tags by hub.tags.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scrollBehavior = rememberTopBarScrollBehavior()
    ScrollToTopEffect(MainTab.Discover) {
        scrollBehavior.expand()
        listState.animateScrollToItem(0)
    }
    val topBarBackdrop = rememberTopBarBackdrop()
    val categoryColumns = if (windowWidth() >= 600.dp) 8 else 4
    Scaffold(
        topBar = {
            BlurredTopBar(topBarBackdrop, scrollBehavior) {
                TopAppBar(
                    modifier = Modifier.pointerInput(Unit) { detectTapGestures { TabScrollRequests.request(MainTab.Discover) } },
                    color = topBarColor(topBarBackdrop),
                    title = stringResource(R.string.tab_discover),
                    scrollBehavior = scrollBehavior,
                    backdrop = topBarBackdrop,
                    actions = {
                        IconButton(onClick = { onNavigate(AppRoute.Search()) }) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Search.vector(),
                                contentDescription = stringResource(R.string.search),
                                tint = ZeroTheme.colors.content,
                            )
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .topBarBlurSource(topBarBackdrop),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 4.dp,
                bottom = innerPadding.calculateBottomPadding() + bottomPadding + 16.dp,
            ),
        ) {
            item(key = "entries") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = HubEdge),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 6.dp),
                ) {
                    items(HubEntries, key = { it.labelRes }) { entry -> EntryPill(entry) { onNavigate(entry.route) } }
                }
            }
            item(key = "weekly") {
                CoverRowSection(
                    title = stringResource(R.string.hub_weekly_hot),
                    row = weekly,
                    ranked = true,
                    onAll = { onNavigate(AppRoute.Ranking()) },
                    onOpen = { onNavigate(AppRoute.AlbumDetail(it.id)) },
                    onRetry = hub::loadWeekly,
                )
            }
            item(key = "latest") {
                CoverRowSection(
                    title = stringResource(R.string.latest_title),
                    row = latest,
                    ranked = false,
                    onAll = { onNavigate(AppRoute.Latest) },
                    onOpen = { onNavigate(AppRoute.AlbumDetail(it.id)) },
                    onRetry = hub::loadLatest,
                )
            }
            item(key = "category-title") { SectionTitle(stringResource(R.string.category_section)) }
            item(key = "categories") {
                val categories = BrowseCategory.entries.filterNot { it == BrowseCategory.All }
                Column(
                    modifier = Modifier.padding(horizontal = HubEdge),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categories.chunked(categoryColumns).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { category ->
                                CategoryTile(stringResource(category.labelRes), Modifier.weight(1f)) {
                                    onNavigate(AppRoute.Ranking(category = category.name))
                                }
                            }
                            repeat(categoryColumns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (tags.isNotEmpty()) {
                item(key = "hot-title") { SectionTitle(stringResource(R.string.hot_tags_title)) }
                item(key = "hot") {
                    TagFlow(
                        tags = tags.take(MaxHotTags),
                        onClick = { onNavigate(AppRoute.Search(it)) },
                        modifier = Modifier.padding(horizontal = HubEdge),
                    )
                }
            }
        }
    }
}

@Composable
private fun EntryPill(entry: HubEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(38.dp)
            .clip(PillShape)
            .background(ZeroTheme.colors.card)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = entry.icon(), contentDescription = null, tint = ZeroTheme.colors.contentMuted, modifier = Modifier.size(18.dp))
        Text(
            text = stringResource(entry.labelRes),
            color = ZeroTheme.colors.content,
            fontSize = 14.sp,
            maxLines = 1,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

/** Section title with an "all" link, followed by a horizontal row of covers. */
@Composable
private fun CoverRowSection(
    title: String,
    row: CoverRow,
    ranked: Boolean,
    onAll: () -> Unit,
    onOpen: (ComicCard) -> Unit,
    onRetry: () -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(title, modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .padding(end = 16.dp, top = 8.dp)
                    .clip(PillShape)
                    .clickable(onClick = onAll)
                    .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = stringResource(R.string.hub_see_all), color = ZeroTheme.colors.contentMuted, fontSize = 13.sp)
                Icon(
                    imageVector = MiuixIcons.Symbol.ChevronForward.vector(),
                    contentDescription = null,
                    tint = ZeroTheme.colors.contentMuted,
                    modifier = Modifier.padding(start = 2.dp).size(12.dp),
                )
            }
        }
        when {
            row.comics.isEmpty() && row.loading -> SkeletonScope {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = HubEdge),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    userScrollEnabled = false,
                ) {
                    items(5) { ComicTileSkeleton(Modifier.width(RowTileWidth)) }
                }
            }
            row.comics.isEmpty() -> StateMessage(errorText(row.error), onRetry = onRetry)
            else -> LazyRow(
                contentPadding = PaddingValues(horizontal = HubEdge),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(row.comics, key = { _, comic -> comic.id }) { index, comic ->
                    if (ranked) RankedTile(index + 1, comic) { onOpen(comic) } else ComicRowTile(comic, onClick = { onOpen(comic) })
                }
            }
        }
    }
}

/** Cover tile with its chart position in the top corner. */
@Composable
private fun RankedTile(rank: Int, comic: ComicCard, onClick: () -> Unit) {
    Box(Modifier.width(RowTileWidth)) {
        ComicTile(comic = comic, onClick = onClick, modifier = Modifier.fillMaxWidth(), hero = true)
        Text(
            text = "$rank",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(6.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun CategoryTile(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(TileShape)
            .background(ZeroTheme.colors.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = ZeroTheme.colors.content,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** Page with a paged comic grid and optional filter rows above it. */
@Composable
fun ComicGridPage(
    title: String,
    state: PagedState,
    onBack: () -> Unit,
    onOpen: (ComicCard) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    header: LazyGridScope.() -> Unit = {},
) {
    val gridState = rememberLazyGridState()
    LoadMoreEffect(gridState, onLoadMore)
    ZeroPageFrame(title = title, onBack = onBack, actions = actions) { padding ->
        LazyVerticalGrid(
            columns = ComicGridCells,
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = GridEdge,
                end = GridEdge,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            header()
            pagedComics(state = state, onOpen = onOpen, onRetry = onRetry)
        }
    }
}

/** Tab row spanning the whole screen width, with the first tab in line with the grid. */
fun LazyGridScope.tabsHeader(key: String, tabs: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) {
        TabRow(
            tabs = tabs,
            selectedTabIndex = selected,
            onTabSelected = onSelect,
            modifier = Modifier.bleed(GridEdge).padding(vertical = 4.dp),
            contentPadding = PaddingValues(horizontal = GridEdge),
        )
    }
}

/** Widens the element by [edge] on both sides, past the padding of its container. */
private fun Modifier.bleed(edge: Dp): Modifier = layout { measurable, constraints ->
    val extra = edge.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra),
    )
    layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
}

/** Paged comics from one fetch function. */
class ComicListViewModel(fetch: suspend (Int) -> Outcome<com.jmcomiccu.comic.ComicPage>) : ViewModel() {
    private val pager = ComicPager(viewModelScope, fetch)

    val list: StateFlow<PagedState> = pager.state

    init {
        pager.refresh()
    }

    fun refresh() = pager.refresh(clear = true)
    fun loadMore() = pager.loadMore()
    fun retry() = pager.retry()
}

/** Newest albums. */
@Composable
fun LatestScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel(key = "latest") { ComicListViewModel { explore.latest(it) } }
    val list by viewModel.list.collectAsStateWithLifecycle()
    ComicGridPage(
        title = stringResource(R.string.latest_title),
        state = list,
        onBack = onBack,
        onOpen = { onNavigate(AppRoute.AlbumDetail(it.id)) },
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
    )
}

/** Random albums; the refresh action draws a new set. */
@Composable
fun RandomScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel(key = "random") {
        ComicListViewModel { page -> if (page == 1) explore.randomRecommend() else Outcome.Ok(com.jmcomiccu.comic.ComicPage(emptyList(), null)) }
    }
    val list by viewModel.list.collectAsStateWithLifecycle()
    ComicGridPage(
        title = stringResource(R.string.random_title),
        state = list,
        onBack = onBack,
        onOpen = { onNavigate(AppRoute.AlbumDetail(it.id)) },
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
        actions = {
            IconButton(onClick = viewModel::refresh) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Refresh.vector(),
                    contentDescription = stringResource(R.string.random_again),
                    tint = ZeroTheme.colors.content,
                )
            }
        },
    )
}

/** Serial schedule by weekday with a tab for finished series. */
class SerialsViewModel(private val explore: ExploreSource) : ViewModel() {
    private val mutableDay = MutableStateFlow(com.jmcomiccu.platform.todayLocalDate().dayOfWeek.isoDayNumber)
    private val pager = ComicPager(viewModelScope) { page -> explore.serials(mutableDay.value, page) }

    val day: StateFlow<Int> = mutableDay.asStateFlow()
    val list: StateFlow<PagedState> = pager.state

    init {
        pager.refresh()
    }

    fun select(day: Int) {
        if (day == mutableDay.value) return
        mutableDay.value = day
        pager.refresh(clear = true)
    }

    fun loadMore() = pager.loadMore()
    fun retry() = pager.retry()
}

/** Serial update schedule. */
@Composable
fun SerialsScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel { SerialsViewModel(explore) }
    val day by viewModel.day.collectAsStateWithLifecycle()
    val list by viewModel.list.collectAsStateWithLifecycle()
    val labels = SerialDays.map { stringResource(it.second) }
    ComicGridPage(
        title = stringResource(R.string.serials_title),
        state = list,
        onBack = onBack,
        onOpen = { onNavigate(AppRoute.AlbumDetail(it.id)) },
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
    ) {
        tabsHeader("days", labels, SerialDays.indexOfFirst { it.first == day }.coerceAtLeast(0)) { viewModel.select(SerialDays[it].first) }
    }
}

private val SerialDays = listOf(
    1 to R.string.day_mon,
    2 to R.string.day_tue,
    3 to R.string.day_wed,
    4 to R.string.day_thu,
    5 to R.string.day_fri,
    6 to R.string.day_sat,
    7 to R.string.day_sun,
    0 to R.string.serials_finished,
)

/** Weekly picks with issue and kind filters. */
class WeekViewModel(private val explore: ExploreSource) : ViewModel() {
    private val mutableMenu = MutableStateFlow<WeekMenu?>(null)
    private val mutableSelection = MutableStateFlow(0 to 0)
    private val mutableError = MutableStateFlow<String?>(null)
    private val pager = ComicPager(viewModelScope) { page ->
        val menu = mutableMenu.value ?: return@ComicPager Outcome.Err("")
        val (issue, kind) = mutableSelection.value
        explore.weekComics(menu.issues[issue].id, menu.kinds[kind].id, page)
    }

    val menu: StateFlow<WeekMenu?> = mutableMenu.asStateFlow()
    val selection: StateFlow<Pair<Int, Int>> = mutableSelection.asStateFlow()
    val error: StateFlow<String?> = mutableError.asStateFlow()
    val list: StateFlow<PagedState> = pager.state

    init {
        loadMenu()
    }

    fun loadMenu() {
        mutableError.value = null
        viewModelScope.launch {
            when (val outcome = explore.weekMenu()) {
                is Outcome.Ok -> if (outcome.value.issues.isEmpty() || outcome.value.kinds.isEmpty()) {
                    mutableError.value = ""
                } else {
                    mutableMenu.value = outcome.value
                    pager.refresh(clear = true)
                }
                is Outcome.Err -> mutableError.value = outcome.message
            }
        }
    }

    fun select(issue: Int = mutableSelection.value.first, kind: Int = mutableSelection.value.second) {
        if (mutableSelection.value == issue to kind) return
        mutableSelection.value = issue to kind
        pager.refresh(clear = true)
    }

    fun loadMore() = pager.loadMore()
    fun retry() = pager.retry()
}

/** Weekly picks. */
@Composable
fun WeekScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel { WeekViewModel(explore) }
    val menu by viewModel.menu.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val list by viewModel.list.collectAsStateWithLifecycle()
    val current = menu
    if (current == null) {
        ZeroPageFrame(title = stringResource(R.string.week_title), onBack = onBack) { padding ->
            Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                if (error != null) StateMessage(errorText(error), onRetry = viewModel::loadMenu) else ListLoading(Modifier.fillMaxSize())
            }
        }
        return
    }
    ComicGridPage(
        title = stringResource(R.string.week_title),
        state = list,
        onBack = onBack,
        onOpen = { onNavigate(AppRoute.AlbumDetail(it.id)) },
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
    ) {
        tabsHeader("issues", current.issues.map { it.title }, selection.first) { viewModel.select(issue = it) }
        tabsHeader("kinds", current.kinds.map { it.title }, selection.second) { viewModel.select(kind = it) }
    }
}

/** State of the featured groups page. */
@Immutable
data class FeaturedState(val sections: List<HomeSection> = emptyList(), val loading: Boolean = true, val error: String? = null)

/** Loads the promoted groups. */
class FeaturedViewModel(private val comics: ComicSource) : ViewModel() {
    private val mutable = MutableStateFlow(FeaturedState())

    val state: StateFlow<FeaturedState> = mutable.asStateFlow()

    init {
        load()
    }

    fun load() {
        mutable.value = mutable.value.copy(loading = true, error = null)
        viewModelScope.launch {
            mutable.value = when (val outcome = comics.homeSections()) {
                is Outcome.Ok -> FeaturedState(outcome.value.filterNot { isEventSection(it.title) }, loading = false)
                is Outcome.Err -> mutable.value.copy(loading = false, error = outcome.message)
            }
        }
    }
}

/** Promoted groups as horizontal rows. */
@Composable
fun FeaturedScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel { FeaturedViewModel(comics) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    ZeroPageFrame(title = stringResource(R.string.featured_title), onBack = onBack) { padding ->
        when {
            state.sections.isEmpty() && state.loading -> ListLoading(Modifier.fillMaxSize().padding(padding))
            state.sections.isEmpty() -> Box(Modifier.padding(top = padding.calculateTopPadding())) {
                StateMessage(errorText(state.error), onRetry = viewModel::load)
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
            ) {
                items(state.sections, key = { it.id }) { section ->
                    SectionTitle(text = section.title.ifEmpty { stringResource(R.string.home_section_untitled) })
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        items(section.comics, key = { it.id }) { comic ->
                            ComicRowTile(comic, onClick = { onNavigate(AppRoute.AlbumDetail(comic.id)) })
                        }
                    }
                }
                item(key = "bottom") { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}

private const val MaxHotTags = 30
