package com.jmcomiccu.feature.community

import com.jmcomiccu.feature.comic.ListLoading
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.core.readableListPadding
import com.jmcomiccu.comic.AccountSource
import com.jmcomiccu.comic.NotificationKind
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.SiteNotification
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.feature.account.SignInFeature
import com.jmcomiccu.feature.account.SignInPage
import com.jmcomiccu.feature.account.appAccount
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.errorText
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Paged notification list of one group. */
@Immutable
data class NotificationsState(
    val kind: NotificationKind = NotificationKind.All,
    val items: List<SiteNotification> = emptyList(),
    val nextPage: Int = 1,
    val loading: Boolean = false,
    val error: String? = null,
    val endReached: Boolean = false,
)

/** Site notifications by group; opening one marks it as read. */
class NotificationsViewModel(private val source: AccountSource) : ViewModel() {
    private val mutable = MutableStateFlow(NotificationsState())
    private var job: Job? = null

    val state: StateFlow<NotificationsState> = mutable.asStateFlow()

    init {
        refresh()
    }

    fun setKind(kind: NotificationKind) {
        if (kind == mutable.value.kind) return
        mutable.value = NotificationsState(kind = kind)
        refresh()
    }

    fun refresh() {
        job?.cancel()
        mutable.update { it.copy(loading = true, error = null) }
        job = viewModelScope.launch { load(page = 1, replace = true) }
    }

    fun loadMore() {
        val current = mutable.value
        if (current.loading || current.endReached || current.error != null) return
        mutable.value = current.copy(loading = true)
        job = viewModelScope.launch { load(page = current.nextPage, replace = false) }
    }

    fun retry() {
        mutable.update { it.copy(error = null) }
        if (mutable.value.items.isEmpty()) refresh() else loadMore()
    }

    /** Marks [item] as read on the server and in the list. */
    fun markRead(item: SiteNotification) {
        if (item.read) return
        mutable.update { state -> state.copy(items = state.items.map { if (it.id == item.id) it.copy(read = true) else it }) }
        viewModelScope.launch { source.markNotificationRead(item.id) }
    }

    private suspend fun load(page: Int, replace: Boolean) {
        val before = mutable.value
        val outcome = source.notifications(before.kind, page)
        if (mutable.value.kind != before.kind) return
        mutable.value = when (outcome) {
            is Outcome.Err -> before.copy(loading = false, error = outcome.message)
            is Outcome.Ok -> {
                val base = if (replace) emptyList() else before.items
                val merged = (base + outcome.value.items).distinctBy { it.id }
                val total = outcome.value.total
                before.copy(
                    items = merged,
                    nextPage = page + 1,
                    loading = false,
                    error = null,
                    endReached = outcome.value.items.isEmpty() ||
                        merged.size == base.size ||
                        (total != null && merged.size >= total),
                )
            }
        }
    }
}

/** Site notifications in three groups. */
@Composable
fun NotificationsScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val account = appAccount()
    ZeroPageFrame(title = stringResource(R.string.notifications_title), onBack = onBack) { padding ->
        if (account == null) {
            SignInPage(padding, SignInFeature.Notifications)
            return@ZeroPageFrame
        }
        val viewModel = appViewModel(key = "notifications:${account.id}") { NotificationsViewModel(accountSource) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val listState = rememberLazyListState()
        val loadMore by rememberUpdatedState(viewModel::loadMore)
        LaunchedEffect(listState) {
            snapshotFlow {
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
            }.distinctUntilChanged().collect { nearEnd -> if (nearEnd) loadMore() }
        }
        Column(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            TabRow(
                tabs = listOf(
                    stringResource(R.string.notifications_all),
                    stringResource(R.string.notifications_follow),
                    stringResource(R.string.notifications_site),
                ),
                selectedTabIndex = state.kind.ordinal,
                onTabSelected = { viewModel.setKind(NotificationKind.entries[it]) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = readableListPadding(top = 4.dp, bottom = padding.calculateBottomPadding() + 12.dp),
            ) {
                items(state.items, key = { it.id }) { item ->
                    NotificationCard(
                        modifier = Modifier.animateItem(),
                        item = item,
                        onClick = {
                            viewModel.markRead(item)
                            item.albumId?.let { onNavigate(AppRoute.AlbumDetail(it)) }
                        },
                    )
                }
                item(key = "footer") {
                    when {
                        state.error != null -> StateMessage(errorText(state.error), onRetry = viewModel::retry)
                        state.loading && state.items.isEmpty() -> ListLoading(cover = false)
                        state.loading -> Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) {
                            LoadingIndicator()
                        }
                        state.endReached && state.items.isEmpty() -> StateMessage(stringResource(R.string.notifications_empty))
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(item: SiteNotification, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
        contentPadding = PaddingValues(12.dp),
        onClick = onClick,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!item.read) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(ZeroTheme.colors.accent))
                }
                Text(
                    text = item.title.ifEmpty { stringResource(R.string.notifications_title) },
                    style = ZeroTheme.typography.label,
                    fontWeight = if (item.read) FontWeight.Normal else FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (item.date.isNotEmpty()) {
                    Text(text = item.date, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted, maxLines = 1)
                }
            }
            if (item.content.isNotEmpty()) {
                Text(
                    text = item.content,
                    style = ZeroTheme.typography.caption,
                    color = if (item.read) ZeroTheme.colors.contentMuted else ZeroTheme.colors.content,
                )
            }
        }
    }
}
