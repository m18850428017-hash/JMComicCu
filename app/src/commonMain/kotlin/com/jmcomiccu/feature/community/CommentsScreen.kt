package com.jmcomiccu.feature.community

import com.jmcomiccu.feature.comic.ListLoading
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.core.readableListPadding
import com.jmcomiccu.comic.AccountSource
import com.jmcomiccu.comic.AlbumComment
import com.jmcomiccu.comic.MemberSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.jmcomiccu.feature.comic.CommentField
import com.jmcomiccu.feature.account.LoginDialog
import com.jmcomiccu.feature.account.appAccount
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.errorText
import com.jmcomiccu.feature.explore.TextEdge
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.SearchBoxClear
import top.yukonga.miuix.kmp.icon.symbol.Send

/** Paged comment list state. */
@Immutable
data class CommentsState(
    val comments: List<AlbumComment> = emptyList(),
    val total: Int? = null,
    val nextPage: Int = 1,
    val loading: Boolean = false,
    val error: String? = null,
    val endReached: Boolean = false,
    val sending: Boolean = false,
)

/** Comments of one album with posting and replies. */
class CommentsViewModel(
    private val source: AccountSource,
    private val albumId: String,
    private val member: MemberSource? = null,
) : ViewModel() {
    private val mutable = MutableStateFlow(CommentsState())
    private val mutableResults = MutableSharedFlow<Outcome<String>>(extraBufferCapacity = 4)
    private val mutableDeletions = MutableSharedFlow<Outcome<String>>(extraBufferCapacity = 4)
    private var job: Job? = null

    val state: StateFlow<CommentsState> = mutable.asStateFlow()

    /** Results of posting. */
    val results: SharedFlow<Outcome<String>> = mutableResults.asSharedFlow()

    /** Results of deleting. */
    val deletions: SharedFlow<Outcome<String>> = mutableDeletions.asSharedFlow()

    init {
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
        if (mutable.value.comments.isEmpty()) refresh() else loadMore()
    }

    /** Posts [text], as a reply when [replyTo] is set; reloads the list on success. */
    fun send(text: String, replyTo: String?) {
        if (text.isBlank() || mutable.value.sending) return
        mutable.update { it.copy(sending = true) }
        viewModelScope.launch {
            val outcome = source.postComment(albumId, text, replyTo)
            mutable.update { it.copy(sending = false) }
            mutableResults.emit(outcome)
            if (outcome is Outcome.Ok) refresh()
        }
    }

    /** Deletes an own [comment] and drops it from the list on success. */
    fun delete(comment: AlbumComment) {
        val source = member ?: return
        viewModelScope.launch {
            val outcome = source.deleteComment(comment.id, albumId)
            mutableDeletions.emit(outcome)
            if (outcome is Outcome.Ok) {
                mutable.update { state ->
                    state.copy(
                        comments = state.comments
                            .filterNot { it.id == comment.id }
                            .map { parent -> parent.copy(replies = parent.replies.filterNot { it.id == comment.id }) },
                        total = state.total?.minus(1)?.coerceAtLeast(0),
                    )
                }
            }
        }
    }

    private suspend fun load(page: Int, replace: Boolean) {
        val before = mutable.value
        mutable.value = when (val outcome = source.comments(albumId, page)) {
            is Outcome.Err -> before.copy(loading = false, error = outcome.message)
            is Outcome.Ok -> {
                val base = if (replace) emptyList() else before.comments
                val merged = (base + outcome.value.comments).distinctBy { it.id }
                val total = outcome.value.total ?: before.total
                before.copy(
                    comments = merged,
                    total = total,
                    nextPage = page + 1,
                    loading = false,
                    error = null,
                    endReached = outcome.value.comments.isEmpty() ||
                        merged.size == base.size ||
                        (total != null && merged.size >= total),
                )
            }
        }
    }
}

/** Comment list of an album with an input bar for comments and replies; [compose] focuses the input on open. */
@Composable
fun CommentsScreen(albumId: String, title: String, onBack: () -> Unit, compose: Boolean = false) {
    val viewModel = appViewModel(key = "comments:$albumId") { CommentsViewModel(accountSource, albumId, member) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val account = appAccount()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val input = rememberTextFieldState()
    var replyTo by remember { mutableStateOf<AlbumComment?>(null) }
    var deleting by remember { mutableStateOf<AlbumComment?>(null) }
    var showLogin by rememberSaveable { mutableStateOf(false) }
    if (showLogin) LoginDialog(onDismiss = { showLogin = false })
    val inputFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (compose && account != null) inputFocus.requestFocus() }

    val sentText = stringResource(R.string.comments_sent)
    val failedText = stringResource(R.string.action_failed)
    LaunchedEffect(viewModel) {
        viewModel.results.collect { outcome ->
            when (outcome) {
                is Outcome.Ok -> {
                    input.clearText()
                    replyTo = null
                    snackbar.showSnackbar(outcome.value.ifBlank { sentText })
                }
                is Outcome.Err -> snackbar.showSnackbar(outcome.message.ifBlank { failedText })
            }
        }
    }
    val deletedText = stringResource(R.string.comments_deleted)
    LaunchedEffect(viewModel) {
        viewModel.deletions.collect { outcome ->
            when (outcome) {
                is Outcome.Ok -> snackbar.showSnackbar(outcome.value.ifBlank { deletedText })
                is Outcome.Err -> snackbar.showSnackbar(outcome.message.ifBlank { failedText })
            }
        }
    }
    val loadMore by rememberUpdatedState(viewModel::loadMore)
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }.distinctUntilChanged().collect { nearEnd -> if (nearEnd) loadMore() }
    }

    ZeroPageFrame(
        title = stringResource(R.string.comments_title),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = readableListPadding(top = 4.dp, bottom = 12.dp),
            ) {
                if (title.isNotEmpty()) {
                    item(key = "title") {
                        Text(
                            text = title,
                            style = ZeroTheme.typography.caption,
                            color = ZeroTheme.colors.contentMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = TextEdge, vertical = 4.dp),
                        )
                    }
                }
                state.total?.let { total ->
                    item(key = "count") {
                        Text(
                            text = stringResource(R.string.comments_count, total),
                            style = ZeroTheme.typography.label,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = TextEdge, vertical = 6.dp),
                        )
                    }
                }
                items(state.comments, key = { it.id }) { comment ->
                    Box(Modifier.animateItem()) {
                        CommentCard(
                            comment = comment,
                            onReply = {
                                replyTo = comment
                                if (account != null) inputFocus.requestFocus() else showLogin = true
                            },
                            onLongPress = if (account != null && comment.username == account.username) ({ deleting = comment }) else null,
                        )
                    }
                }
                item(key = "footer") {
                    when {
                        state.error != null -> StateMessage(errorText(state.error), onRetry = viewModel::retry)
                        state.loading && state.comments.isEmpty() -> ListLoading(cover = false)
                        state.loading -> Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) {
                            LoadingIndicator()
                        }
                        state.endReached && state.comments.isEmpty() -> StateMessage(stringResource(R.string.comments_empty))
                    }
                }
            }
            InputBar(
                signedIn = account != null,
                replyTo = replyTo,
                sending = state.sending,
                onCancelReply = { replyTo = null },
                onSignIn = { showLogin = true },
                input = input,
                placeholder = stringResource(if (replyTo == null) R.string.comments_write else R.string.comments_reply_hint),
                focus = inputFocus,
                canSend = input.text.isNotBlank(),
                onSend = { viewModel.send(input.text.toString(), replyTo?.id) },
            )
        }
    }
    deleting?.let { comment ->
        ConfirmDialog(
            title = stringResource(R.string.comments_delete),
            message = comment.content,
            onDismiss = { deleting = null },
            onConfirm = {
                deleting = null
                viewModel.delete(comment)
            },
        )
    }
}

@Composable
private fun InputBar(
    signedIn: Boolean,
    replyTo: AlbumComment?,
    sending: Boolean,
    onCancelReply: () -> Unit,
    onSignIn: () -> Unit,
    input: TextFieldState,
    placeholder: String,
    focus: FocusRequester,
    canSend: Boolean,
    onSend: () -> Unit,
) {
    val colors = ZeroTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)),
    ) {
        if (signedIn && replyTo != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp)
                    .clip(PillShape)
                    .background(colors.accent.copy(alpha = 0.1f))
                    .clickable(onClick = onCancelReply)
                    .padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
            ) {
                Text(
                    text = stringResource(R.string.comments_replying, replyTo.username),
                    style = ZeroTheme.typography.caption,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    imageVector = MiuixIcons.Symbol.SearchBoxClear.vector(),
                    contentDescription = stringResource(R.string.comments_cancel_reply),
                    tint = colors.accent,
                    modifier = Modifier.padding(start = 4.dp).size(14.dp),
                )
            }
        }
        CommentField(
            state = input,
            placeholder = if (signedIn) placeholder else stringResource(R.string.comments_login),
            canSend = canSend,
            onSend = onSend,
            modifier = Modifier.fillMaxWidth(),
            sending = sending,
            focus = focus,
            onSignIn = onSignIn.takeUnless { signedIn },
        )
    }
}

private val InputHeight = 42.dp
private val InputShape = RoundedCornerShape(21.dp)
private val PillShape = RoundedCornerShape(50)

/** Round avatar of a commenter: the picture when there is one, otherwise the first letter of the name. */
@Composable
internal fun CommentAvatar(comment: AlbumComment, size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(ZeroTheme.colors.content.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = comment.username.take(1).uppercase().ifEmpty { "?" },
            style = ZeroTheme.typography.label,
            fontWeight = FontWeight.SemiBold,
            color = ZeroTheme.colors.contentMuted,
        )
        if (comment.avatarUrl != null) {
            AsyncImage(
                model = comment.avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun CommentCard(comment: AlbumComment, onReply: () -> Unit, onLongPress: (() -> Unit)? = null) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
        contentPadding = PaddingValues(14.dp),
        onClick = onReply,
        onLongPress = onLongPress,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CommentAvatar(comment, 38.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = comment.username.ifEmpty { stringResource(R.string.comments_anonymous) },
                    style = ZeroTheme.typography.label,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (comment.createdAt.isNotEmpty()) {
                    Text(
                        text = comment.createdAt,
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.contentMuted,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Text(
                    text = comment.content,
                    style = ZeroTheme.typography.body,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (comment.replies.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ZeroTheme.colors.content.copy(alpha = 0.04f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        comment.replies.forEach { ReplyLine(it) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.comments_reply),
                        style = ZeroTheme.typography.caption,
                        fontWeight = FontWeight.Medium,
                        color = ZeroTheme.colors.contentMuted,
                        modifier = Modifier.weight(1f),
                    )
                    comment.likes?.takeIf { it > 0 }?.let { likes ->
                        Text(
                            text = stringResource(R.string.comments_likes, likes),
                            style = ZeroTheme.typography.caption,
                            color = ZeroTheme.colors.contentMuted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplyLine(reply: AlbumComment) {
    val name = reply.username.ifEmpty { stringResource(R.string.comments_anonymous) }
    BasicText(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = ZeroTheme.colors.content)) { append(name) }
            append("  ")
            append(reply.content)
        },
        style = ZeroTheme.typography.label.copy(color = ZeroTheme.colors.contentMuted),
    )
}

/** Comment block of the album page: the newest comments and an entry for writing one. */
@Composable
internal fun CommentsPreview(albumId: String, count: Int?, onOpen: () -> Unit, onCompose: () -> Unit) {
    val viewModel = appViewModel(key = "comments-preview:$albumId") { CommentsViewModel(accountSource, albumId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val total = state.total ?: count
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        contentPadding = PaddingValues(16.dp),
        onClick = onOpen,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = stringResource(R.string.comments_title), style = ZeroTheme.typography.body, fontWeight = FontWeight.SemiBold)
            if (total != null && total > 0) {
                Text(
                    text = "$total",
                    style = ZeroTheme.typography.label,
                    color = ZeroTheme.colors.contentMuted,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(text = stringResource(R.string.hub_see_all), style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted)
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.vector(),
                contentDescription = null,
                tint = ZeroTheme.colors.contentMuted,
                modifier = Modifier.padding(start = 2.dp).size(12.dp),
            )
        }
        val shown = state.comments.take(PreviewSize)
        when {
            shown.isEmpty() && state.loading -> Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
                LoadingIndicator(modifier = Modifier.size(20.dp))
            }
            shown.isEmpty() -> Text(
                text = stringResource(if (state.error != null) R.string.load_failed else R.string.comments_empty),
                style = ZeroTheme.typography.label,
                color = ZeroTheme.colors.contentMuted,
                modifier = Modifier.padding(top = 12.dp),
            )
            else -> Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                shown.forEach { comment ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CommentAvatar(comment, 28.dp)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = comment.username.ifEmpty { stringResource(R.string.comments_anonymous) },
                                style = ZeroTheme.typography.caption,
                                color = ZeroTheme.colors.contentMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(text = comment.content, style = ZeroTheme.typography.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
                .height(InputHeight)
                .clip(InputShape)
                .background(ZeroTheme.colors.content.copy(alpha = 0.06f))
                .clickable(onClick = onCompose)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.comments_write),
                style = ZeroTheme.typography.body,
                color = ZeroTheme.colors.contentMuted,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = MiuixIcons.Symbol.Send.vector(),
                contentDescription = null,
                tint = ZeroTheme.colors.contentMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private const val PreviewSize = 3
