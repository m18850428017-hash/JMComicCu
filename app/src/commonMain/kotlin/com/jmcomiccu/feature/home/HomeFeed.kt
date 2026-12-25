package com.jmcomiccu.feature.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.jmcomiccu.R
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.coverRequest
import com.jmcomiccu.data.feed.FeedChannel
import com.jmcomiccu.data.feed.FeedItem
import com.jmcomiccu.data.feed.FeedRepository
import com.jmcomiccu.data.feed.TasteModel
import com.jmcomiccu.data.feed.TasteRepository
import com.jmcomiccu.data.ReadingHistoryRepository
import com.jmcomiccu.feature.comic.FeedSkeleton
import com.jmcomiccu.feature.comic.LocalCoverHero
import com.jmcomiccu.feature.comic.HeroAnchor
import com.jmcomiccu.feature.comic.heroAnchor
import com.jmcomiccu.feature.comic.heroSource
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.errorText
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.PullToRefresh
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TopBarScroll
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Screens of the home feed, four cards each. */
@Immutable
data class FeedUiState(
    val pages: List<List<FeedItem>> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    /** True while a pull to refresh replaces the shown screens. */
    val refreshing: Boolean = false,
    val error: String? = null,
)

/** Feeds the home pager, reports shows, skips, clicks and dislikes, and re-ranks unseen screens after a click. */
class FeedViewModel(
    private val feed: FeedRepository,
    private val taste: TasteRepository,
    history: ReadingHistoryRepository? = null,
) : ViewModel() {
    private val mutable = MutableStateFlow(FeedUiState())
    private val shownPages = mutableSetOf<Int>()
    private val skippedPages = mutableSetOf<Int>()
    private val clickedIds = mutableSetOf<String>()
    private var visibleIndex = 0
    private var adaptJob: Job? = null

    val state: StateFlow<FeedUiState> = mutable.asStateFlow()

    init {
        history?.let { taste.bootstrap(it.records.value) }
        refresh()
    }

    /** Starts a new feed; the shown screens stay until the new ones arrive. */
    fun refresh() {
        val current = mutable.value
        if (current.refreshing) return
        adaptJob?.cancel()
        mutable.value = if (current.pages.isEmpty()) FeedUiState(loading = true) else current.copy(refreshing = true)
        viewModelScope.launch {
            feed.restart()
            val outcome = feed.next(PageSize * InitialPages)
            shownPages.clear()
            skippedPages.clear()
            visibleIndex = 0
            mutable.value = when (outcome) {
                is Outcome.Ok -> FeedUiState(pages = outcome.value.chunked(PageSize).filter { it.size == PageSize }, loading = false)
                is Outcome.Err -> mutable.value.copy(loading = false, refreshing = false, error = outcome.message)
            }
        }
    }

    /** Appends more screens unless a load is running. */
    fun loadMore() {
        val current = mutable.value
        if (current.loading || current.loadingMore || current.refreshing) return
        mutable.value = current.copy(loadingMore = true)
        viewModelScope.launch {
            val outcome = feed.next(PageSize * MorePages)
            mutable.update { state ->
                val added = (outcome as? Outcome.Ok)?.value.orEmpty().chunked(PageSize).filter { it.size == PageSize }
                state.copy(pages = state.pages + added, loadingMore = false)
            }
        }
    }

    /** Notes that screen [index] is the one on top. */
    fun visible(index: Int) {
        visibleIndex = index
    }

    /** Counts the cards of screen [index] as shown once and earlier unopened screens as skipped. */
    fun shown(index: Int) {
        val pages = mutable.value.pages
        val page = pages.getOrNull(index) ?: return
        shownPages.filter { it < index && it !in skippedPages }.forEach { passed ->
            skippedPages += passed
            pages.getOrNull(passed)?.map { it.card }?.filter { it.id !in clickedIds }?.let(taste::skipped)
        }
        if (!shownPages.add(index)) return
        page.groupBy { it.channel.statKey }.forEach { (key, items) -> taste.showed(items.map { it.card }, key) }
    }

    /** Counts a click on [item] and re-ranks the screens after the current one while its page is open. */
    fun opened(item: FeedItem) {
        clickedIds += item.card.id
        taste.clicked(item.channel.statKey)
        adapt(visibleIndex + 1, AdaptDelayMillis)
    }

    /** A tag of [item] the user can hide: its channel tag or the first known tag. */
    fun tagOf(item: FeedItem): String? = when (val channel = item.channel) {
        is FeedChannel.Tag -> channel.tag
        is FeedChannel.Hot -> channel.tag
        else -> taste.state.value.features[item.card.id]?.tags?.firstOrNull()
    }

    /** Hides [item], lowers its channel and puts a new card in its place. */
    fun dislike(item: FeedItem) {
        taste.disliked(item.card.id, item.channel.statKey, item.card)
        replace(item)
    }

    /** Blocks the author of [item] and drops that author from the coming screens. */
    fun muteAuthor(item: FeedItem) {
        if (item.card.author.isBlank()) return
        taste.mute(TasteModel.AuthorPrefix + item.card.author.trim())
        dislike(item)
        adapt(visibleIndex + 1, 0L)
    }

    /** Blocks [tag] and drops it from the coming screens. */
    fun muteTag(item: FeedItem, tag: String) {
        taste.mute(TasteModel.TagPrefix + tag)
        dislike(item)
        adapt(visibleIndex + 1, 0L)
    }

    private fun replace(item: FeedItem) {
        viewModelScope.launch {
            val replacement = (feed.next(1) as? Outcome.Ok)?.value?.firstOrNull()
            mutable.update { state ->
                state.copy(
                    pages = state.pages.map { page ->
                        page.mapNotNull { if (it.card.id == item.card.id) replacement else it }
                    },
                )
            }
        }
    }

    /** Rebuilds up to [AdaptPages] screens from [from] on with the current profile after [delayMillis]. */
    private fun adapt(from: Int, delayMillis: Long) {
        adaptJob?.cancel()
        adaptJob = viewModelScope.launch {
            delay(delayMillis)
            val current = mutable.value
            if (current.loading || current.refreshing) return@launch
            val stale = current.pages.drop(from).take(AdaptPages)
            if (stale.isEmpty()) return@launch
            feed.requeue(stale.flatten())
            val fresh = (feed.next(stale.size * PageSize) as? Outcome.Ok)?.value.orEmpty()
                .chunked(PageSize).filter { it.size == PageSize }
            if (fresh.isEmpty()) return@launch
            shownPages.removeAll { it >= from }
            skippedPages.removeAll { it >= from }
            mutable.update { state ->
                if (state.pages.size < from) {
                    state
                } else {
                    state.copy(pages = state.pages.take(from) + fresh + state.pages.drop(from + stale.size))
                }
            }
        }
    }

    private companion object {
        const val PageSize = 4
        const val InitialPages = 3
        const val MorePages = 3
        const val AdaptPages = 4
        const val AdaptDelayMillis = 2_500L
    }
}

/** Vertical pager of four-card screens; pulling down on the first screen starts a new feed. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeFeed(
    viewModel: FeedViewModel,
    contentPadding: PaddingValues,
    topBarScroll: TopBarScroll,
    onNavigate: (AppRoute) -> Unit,
    scrollToTopRequests: Int = 0,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var menuFor by remember { mutableStateOf<FeedItem?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = feedColumns(maxWidth, maxHeight)
        when {
            state.pages.isEmpty() && state.loading -> FeedSkeleton(contentPadding, columns)
            state.pages.isEmpty() -> Box(Modifier.fillMaxSize().padding(contentPadding)) {
                StateMessage(errorText(state.error), onRetry = viewModel::refresh)
            }
            else -> {
                val listState = rememberLazyListState()
                val pageHeight = (maxHeight - contentPadding.calculateTopPadding() - contentPadding.calculateBottomPadding())
                    .coerceAtLeast(MinPageHeight)
                LaunchedEffect(scrollToTopRequests) {
                    if (scrollToTopRequests > 0) {
                        topBarScroll.expand()
                        listState.animateScrollToItem(0)
                    }
                }
                LaunchedEffect(listState) {
                    snapshotFlow { listState.firstVisibleItemIndex }.collectLatest { page ->
                        viewModel.visible(page)
                        if (page >= state.pages.size - 2) viewModel.loadMore()
                        delay(ShownDelayMillis)
                        viewModel.shown(page)
                    }
                }
                PullToRefresh(
                    isRefreshing = state.refreshing,
                    onRefresh = viewModel::refresh,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = contentPadding.calculateTopPadding()),
                    topBarScroll = topBarScroll,
                    refreshTexts = listOf(
                        stringResource(R.string.feed_pull_refresh),
                        stringResource(R.string.feed_release_refresh),
                        stringResource(R.string.feed_refreshing),
                        stringResource(R.string.feed_refreshed),
                    ),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().nestedScroll(topBarScroll.nestedScrollConnection),
                        contentPadding = contentPadding,
                    ) {
                        items(
                            count = state.pages.size,
                            key = { index -> state.pages[index].joinToString { it.card.id } },
                        ) { index ->
                            Box(Modifier.fillMaxWidth().height(pageHeight)) {
                                FeedScreen(
                                    items = state.pages[index],
                                    columns = columns,
                                    onOpen = { item ->
                                        viewModel.opened(item)
                                        onNavigate(AppRoute.AlbumDetail(item.card.id))
                                    },
                                    onMenu = { menuFor = it },
                                )
                            }
                        }
                        item(key = "more") {
                            Box(Modifier.fillMaxWidth().height(MoreFooterHeight), contentAlignment = Alignment.Center) {
                                if (state.loadingMore) LoadingIndicator() else Text(
                                    text = stringResource(R.string.feed_pull_more),
                                    style = ZeroTheme.typography.caption,
                                    color = ZeroTheme.colors.contentMuted,
                                )
                            }
                            LaunchedEffect(Unit) { viewModel.loadMore() }
                        }
                    }
                }
            }
        }
    }
    menuFor?.let { item ->
        ManagedBottomSheet(onDismiss = { menuFor = null }, title = item.card.title) {
            Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                ListRow(
                    title = stringResource(R.string.feed_not_interested),
                    summary = stringResource(R.string.feed_not_interested_summary),
                    onClick = {
                        close {
                            menuFor = null
                            viewModel.dislike(item)
                        }
                    },
                )
                if (item.card.author.isNotBlank()) {
                    ListRow(
                        title = stringResource(R.string.feed_mute_author, item.card.author),
                        summary = stringResource(R.string.feed_mute_author_summary),
                        onClick = {
                            close {
                                menuFor = null
                                viewModel.muteAuthor(item)
                            }
                        },
                    )
                }
                val tag = remember(item) { viewModel.tagOf(item) }
                if (tag != null) {
                    ListRow(
                        title = stringResource(R.string.feed_mute_tag, tag),
                        summary = stringResource(R.string.feed_mute_tag_summary),
                        onClick = {
                            close {
                                menuFor = null
                                viewModel.muteTag(item, tag)
                            }
                        },
                    )
                }
                ListRow(
                    title = stringResource(R.string.feed_open),
                    summary = feedReason(item.channel),
                    onClick = {
                        close {
                            menuFor = null
                            viewModel.opened(item)
                            onNavigate(AppRoute.AlbumDetail(item.card.id))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun FeedScreen(items: List<FeedItem>, columns: Int, onOpen: (FeedItem) -> Unit, onMenu: (FeedItem) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items.chunked(columns).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { item ->
                    FeedCard(item, Modifier.weight(1f).fillMaxSize(), onClick = { onOpen(item) }, onLongClick = { onMenu(item) })
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedCard(item: FeedItem, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val context = LocalContext.current
    val request = remember(item.card.coverUrl) { coverRequest(context, item.card.coverUrl) }
    val hero = LocalCoverHero.current
    val reduced = LocalReducedMotion.current
    val anchor = remember { HeroAnchor() }
    Box(
        modifier = modifier
            .heroAnchor(anchor)
            .clip(CardShape)
            .background(ZeroTheme.colors.card)
            .combinedClickable(
                onClick = {
                    val source = anchor.bounds()
                    if (!reduced && source != null) {
                        hero.launch(item.card.id, item.card.coverUrl, item.card.title, source, CardRadius)
                    }
                    onClick()
                },
                onLongClick = onLongClick,
            ),
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().heroSource(hero, item.card.id),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                .padding(start = 10.dp, end = 10.dp, top = 28.dp, bottom = 10.dp),
        ) {
            Text(
                text = feedReason(item.channel),
                style = ZeroTheme.typography.caption,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.18f))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = item.card.title,
                style = ZeroTheme.typography.label,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Short reason shown on a feed card. */
@Composable
fun feedReason(channel: FeedChannel): String = when (channel) {
    is FeedChannel.Tag -> stringResource(R.string.feed_reason_tag, channel.tag)
    is FeedChannel.Author -> stringResource(R.string.feed_reason_author, channel.author)
    is FeedChannel.Hot -> stringResource(R.string.feed_reason_hot, channel.tag)
    FeedChannel.Latest -> stringResource(R.string.feed_reason_latest)
    FeedChannel.Weekly -> stringResource(R.string.feed_reason_weekly)
    FeedChannel.Random -> stringResource(R.string.feed_reason_random)
    is FeedChannel.Related -> stringResource(R.string.feed_reason_related, channel.title)
}

/** Cards per row: four in one row on wide, low screens, two rows of two on the rest. */
internal fun feedColumns(width: Dp, height: Dp): Int = if (width >= WideFeedMinWidth && width > height) 4 else 2

private val MinPageHeight = 240.dp
private val MoreFooterHeight = 96.dp
private val WideFeedMinWidth = 560.dp
private val CardRadius = 18.dp
private val CardShape = RoundedCornerShape(CardRadius)

private const val ShownDelayMillis = 900L
