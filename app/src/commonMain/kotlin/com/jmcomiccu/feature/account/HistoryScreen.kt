package com.jmcomiccu.feature.account

import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.AccountSource
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.ComicPager
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.PagedState
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.jmcomiccu.data.ReadingRecord
import com.jmcomiccu.feature.comic.GridEdge
import com.jmcomiccu.feature.comic.ComicCover
import com.jmcomiccu.feature.comic.ComicGridCells
import com.jmcomiccu.feature.comic.LoadMoreEffect
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.pagedComics
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete

/** Paged watch history kept by the server. */
class CloudHistoryViewModel(private val source: AccountSource) : ViewModel() {
    private val pager = ComicPager(viewModelScope) { page -> source.watchHistory(page) }
    private val mutableResults = MutableSharedFlow<Outcome<Unit>>(extraBufferCapacity = 4)

    val items: StateFlow<PagedState> = pager.state

    /** Results of removals. */
    val results: SharedFlow<Outcome<Unit>> = mutableResults.asSharedFlow()

    init {
        pager.refresh()
    }

    fun loadMore() = pager.loadMore()

    fun retry() = pager.retry()

    /** Removes [albumId] from the server history and reloads the list. */
    fun remove(albumId: String) {
        viewModelScope.launch {
            val outcome = source.deleteWatchHistory(albumId)
            mutableResults.emit(outcome)
            pager.refresh()
        }
    }
}

/** Reading history: positions saved on this device and the history of the signed-in account. */
@Composable
fun HistoryScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val container = appContainer()
    val records by container.history.records.collectAsStateWithLifecycle()
    val account = appAccount()
    var tab by rememberSaveable { mutableStateOf(0) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var pendingRemoval by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }

    ZeroPageFrame(
        title = stringResource(R.string.history_title),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        actions = {
            if (tab == 0 && records.isNotEmpty()) {
                IconButton(onClick = { confirmClear = true }) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Delete.vector(),
                        contentDescription = stringResource(R.string.history_clear),
                        tint = ZeroTheme.colors.content,
                    )
                }
            }
        },
    ) { padding ->
        if (tab == 1 && account == null) SignInPage(padding, SignInFeature.History)
        Column(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            TabRow(
                tabs = listOf(stringResource(R.string.history_local), stringResource(R.string.history_cloud)),
                selectedTabIndex = tab,
                onTabSelected = { tab = it },
                modifier = Modifier.padding(vertical = 4.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
            )
            val bottom = padding.calculateBottomPadding() + 12.dp
            when {
                tab == 0 -> LocalHistory(
                    records = records,
                    bottom = bottom,
                    onOpen = { onNavigate(AppRoute.AlbumDetail(it.albumId)) },
                    onRemove = { pendingRemoval = it.albumId },
                )
                account == null -> Unit
                else -> CloudHistory(accountId = account.id, bottom = bottom, snackbar = snackbar, onNavigate = onNavigate)
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.history_clear),
            message = stringResource(R.string.history_clear_message),
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                container.history.clear()
            },
        )
    }
    pendingRemoval?.let { albumId ->
        ConfirmDialog(
            title = stringResource(R.string.history_remove),
            message = records.firstOrNull { it.albumId == albumId }?.title.orEmpty(),
            onDismiss = { pendingRemoval = null },
            onConfirm = {
                pendingRemoval = null
                container.history.remove(albumId)
            },
        )
    }
}

@Composable
private fun LocalHistory(
    records: List<ReadingRecord>,
    bottom: Dp,
    onOpen: (ReadingRecord) -> Unit,
    onRemove: (ReadingRecord) -> Unit,
) {
    if (records.isEmpty()) {
        StateMessage(message = stringResource(R.string.history_empty))
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = bottom),
    ) {
        items(records, key = { it.albumId }) { record ->
            HistoryRow(record, onClick = { onOpen(record) }, onLongPress = { onRemove(record) })
        }
    }
}

@Composable
private fun HistoryRow(record: ReadingRecord, onClick: () -> Unit, onLongPress: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
        contentPadding = PaddingValues(10.dp),
        onClick = onClick,
        onLongPress = onLongPress,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ComicCover(record.coverUrl, Modifier.width(60.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = record.title,
                    style = ZeroTheme.typography.label,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = progressText(record),
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val now = platformCurrentTimeMillis()
                Text(
                    text = if (now - record.updatedAt < DateUtils.MINUTE_IN_MILLIS) {
                        stringResource(R.string.history_just_now)
                    } else {
                        DateUtils.getRelativeTimeSpanString(record.updatedAt, now, DateUtils.MINUTE_IN_MILLIS).toString()
                    },
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                )
            }
        }
    }
}

/** Chapter and page of a [ReadingRecord], such as "第3话 · 第5/24页". */
@Composable
internal fun progressText(record: ReadingRecord): String {
    val page = if (record.pageCount > 0) {
        stringResource(R.string.history_page_of, record.page + 1, record.pageCount)
    } else {
        stringResource(R.string.history_page, record.page + 1)
    }
    val chapter = record.chapterNumber ?: return page
    return stringResource(R.string.chapter_number, chapter) + " · " + page
}

@Composable
private fun CloudHistory(accountId: String, bottom: Dp, snackbar: SnackbarHostState, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel(key = "cloudHistory:$accountId") { CloudHistoryViewModel(accountSource) }
    val items by viewModel.items.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    var removeFor by remember { mutableStateOf<ComicCard?>(null) }
    LoadMoreEffect(gridState, viewModel::loadMore)

    val removedText = stringResource(R.string.history_cloud_removed)
    val failedText = stringResource(R.string.action_failed)
    LaunchedEffect(viewModel) {
        viewModel.results.collect { outcome ->
            snackbar.showSnackbar(
                when (outcome) {
                    is Outcome.Ok -> removedText
                    is Outcome.Err -> outcome.message.ifBlank { failedText }
                },
            )
        }
    }

    LazyVerticalGrid(
        columns = ComicGridCells,
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = GridEdge, end = GridEdge, top = 8.dp, bottom = bottom),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        pagedComics(
            state = items,
            onOpen = { onNavigate(AppRoute.AlbumDetail(it.id)) },
            onRetry = viewModel::retry,
            onLongPress = { removeFor = it },
        )
    }

    removeFor?.let { comic ->
        ConfirmDialog(
            title = stringResource(R.string.history_cloud_remove),
            message = comic.title,
            onDismiss = { removeFor = null },
            onConfirm = {
                removeFor = null
                viewModel.remove(comic.id)
            },
        )
    }
}
