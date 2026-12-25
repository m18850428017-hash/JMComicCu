package com.jmcomiccu.feature.explore

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import com.jmcomiccu.feature.comic.ListLoading
import com.jmcomiccu.feature.comic.MediaListSkeleton
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.jmcomiccu.R
import com.jmcomiccu.comic.ListPager
import com.jmcomiccu.comic.ListState
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.Paged
import com.jmcomiccu.comic.coverRequest
import com.jmcomiccu.core.readableListPadding
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.errorText
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.Text
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SnackbarHostState

/** One-shot load result of a detail page. */
@Immutable
sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Ready<T>(val value: T) : Loadable<T>
    data class Failed(val message: String) : Loadable<Nothing>
}

/** Base view model with a snackbar message stream. */
abstract class MessageViewModel : ViewModel() {
    private val mutableMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Short messages for the snackbar. */
    val messages: SharedFlow<String> = mutableMessages.asSharedFlow()

    protected fun say(message: String) {
        if (message.isNotBlank()) mutableMessages.tryEmit(message)
    }

    /** Reports the message of [outcome]. */
    protected fun report(outcome: Outcome<String>) = when (outcome) {
        is Outcome.Ok -> say(outcome.value)
        is Outcome.Err -> say(outcome.message)
    }
}

/** Loads one value from [fetch]. */
class LoadViewModel<T>(private val fetch: suspend () -> Outcome<T>) : MessageViewModel() {
    private val mutable = MutableStateFlow<Loadable<T>>(Loadable.Loading)

    val state: StateFlow<Loadable<T>> = mutable.asStateFlow()

    init {
        reload()
    }

    /** Loads again; the old value stays shown while [quiet] is true. */
    fun reload(quiet: Boolean = false) {
        if (!quiet) mutable.value = Loadable.Loading
        viewModelScope.launch {
            mutable.value = when (val outcome = fetch()) {
                is Outcome.Ok -> Loadable.Ready(outcome.value)
                is Outcome.Err -> if (quiet && mutable.value is Loadable.Ready) mutable.value else Loadable.Failed(outcome.message)
            }
        }
    }

    /** Replaces the loaded value. */
    fun update(transform: (T) -> T) {
        val current = mutable.value
        if (current is Loadable.Ready) mutable.value = Loadable.Ready(transform(current.value))
    }

    /** Runs [action] and reports its message. */
    fun act(action: suspend () -> Outcome<String>, onOk: () -> Unit = {}) {
        viewModelScope.launch {
            val outcome = action()
            report(outcome)
            if (outcome is Outcome.Ok) onOk()
        }
    }
}

/** Paged list of one item type. */
class PagedListViewModel<T>(key: (T) -> String, fetch: suspend (Int) -> Outcome<Paged<T>>) : MessageViewModel() {
    private val pager = ListPager(viewModelScope, key, fetch)

    val list: StateFlow<ListState<T>> = pager.state

    init {
        pager.refresh()
    }

    fun refresh() = pager.refresh(clear = true)
    fun loadMore() = pager.loadMore()
    fun retry() = pager.retry()

    /** Removes items matching [predicate]. */
    fun remove(predicate: (T) -> Boolean) = pager.remove(predicate)

    /** Runs [action], reports its message and calls [onOk] on success. */
    fun act(action: suspend () -> Outcome<String>, onOk: () -> Unit = {}) {
        viewModelScope.launch {
            val outcome = action()
            report(outcome)
            if (outcome is Outcome.Ok) onOk()
        }
    }
}

/** Shows [messages] in [snackbar]. */
@Composable
fun MessageEffect(messages: Flow<String>, snackbar: SnackbarHostState) {
    LaunchedEffect(messages) { messages.collect { snackbar.showSnackbar(it) } }
}

/** Loading, error or [content] of a [Loadable], cross-fading between them. */
@Composable
fun <T> LoadableContent(state: Loadable<T>, padding: PaddingValues, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    AnimatedContent(
        targetState = state,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = { fadeIn(tween(FadeMillis)) togetherWith fadeOut(tween(FadeMillis / 2)) using null },
        contentKey = { state ->
            when (state) {
                Loadable.Loading -> "loading"
                is Loadable.Failed -> "failed"
                is Loadable.Ready -> "ready"
            }
        },
        label = "loadable",
    ) { current ->
        when (current) {
            Loadable.Loading -> ListLoading(Modifier.fillMaxSize().padding(padding))
            is Loadable.Failed -> Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                StateMessage(errorText(current.message), onRetry = onRetry)
            }
            is Loadable.Ready -> content(current.value)
        }
    }
}

private const val FadeMillis = 220

/** List items of a [ListState] followed by a loading, error or end footer. */
fun <T> LazyListScope.pagedItems(
    state: ListState<T>,
    key: (T) -> String,
    onRetry: () -> Unit,
    empty: (@Composable () -> Unit)? = null,
    content: @Composable LazyItemScope.(T) -> Unit,
) {
    if (state.items.isEmpty() && state.loading && state.error == null) {
        item(key = "loading") { Box(Modifier.animateItem()) { MediaListSkeleton() } }
        return
    }
    items(state.items, key = key) { Box(Modifier.animateItem()) { content(it) } }
    item(key = if (state.items.isEmpty()) "footer:empty" else "footer") {
        if (empty != null && state.items.isEmpty() && state.endReached && state.error == null) {
            empty()
        } else {
            ListFooter(
                loading = state.loading && !state.refreshing,
                error = state.error,
                endReached = state.endReached,
                empty = state.items.isEmpty(),
                onRetry = onRetry,
            )
        }
    }
}

/** Footer of a paged list. */
@Composable
fun ListFooter(loading: Boolean, error: String?, endReached: Boolean, empty: Boolean, onRetry: () -> Unit) {
    when {
        error != null -> StateMessage(errorText(error), onRetry = onRetry)
        loading -> Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
        endReached && empty -> StateMessage(stringResource(R.string.empty_list))
        else -> Spacer(Modifier.height(72.dp))
    }
}

/** Calls [onLoadMore] when the list scrolls near its last item. */
@Composable
fun ListLoadMoreEffect(listState: LazyListState, onLoadMore: () -> Unit, threshold: Int = 4) {
    val callback by rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount to (info.totalItemsCount > 0 && last >= info.totalItemsCount - threshold)
        }
            .distinctUntilChanged()
            .collect { (_, nearEnd) -> if (nearEnd) callback() }
    }
}

/** Remote image cropped to its box; a blank box when [url] is null. */
@Composable
fun RemoteImage(url: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val base = modifier.background(ZeroTheme.colors.outline.copy(alpha = 0.12f))
    if (url == null) {
        Box(base)
        return
    }
    val request = remember(url) { coverRequest(context, url) }
    AsyncImage(model = request, contentDescription = null, contentScale = contentScale, modifier = base)
}

/** Card row with a thumbnail, a title and up to two lines below it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaRow(
    title: String,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    caption: String? = null,
    imageWidth: Dp = 72.dp,
    imageRatio: Float = 3f / 4f,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BlockEdge, vertical = 5.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ZeroTheme.colors.card)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RemoteImage(
            url = imageUrl,
            modifier = Modifier.width(imageWidth).aspectRatio(imageRatio).clip(RoundedCornerShape(10.dp)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = ZeroTheme.typography.body,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.takeIf { it.isNotBlank() }?.let {
                Text(text = it, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            caption?.takeIf { it.isNotBlank() }?.let {
                Text(text = it, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Outer margin of cards, fields, buttons and tab rows. */
val BlockEdge = 12.dp

/** Start of text on the page background, level with section titles and the text inside list cards. */
val TextEdge = 28.dp

/** Padding of a lazy list under a page frame. */
@Composable
@ReadOnlyComposable
fun listPadding(padding: PaddingValues, top: Dp = 4.dp): PaddingValues =
    readableListPadding(top = padding.calculateTopPadding() + top, bottom = padding.calculateBottomPadding() + 16.dp)
