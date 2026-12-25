package com.jmcomiccu.feature.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.AccountSource
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.ComicPager
import com.jmcomiccu.comic.FavoriteFolder
import com.jmcomiccu.comic.FavoriteOrder
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.PagedState
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.jmcomiccu.data.AccountRepository
import com.jmcomiccu.feature.comic.GridEdge
import com.jmcomiccu.feature.comic.ComicGridCells
import com.jmcomiccu.feature.comic.LoadMoreEffect
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.pagedComics
import com.jmcomiccu.feature.explore.BlockEdge
import com.jmcomiccu.feature.shelf.NameDialog
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Ok

/** Paged favorites of the signed-in account, by folder. */
class FavoritesViewModel(private val source: AccountSource, private val account: AccountRepository) : ViewModel() {
    private val mutableOrder = MutableStateFlow(FavoriteOrder.Added)
    private val mutableFolder = MutableStateFlow("")
    private val mutableFolders = MutableStateFlow<List<FavoriteFolder>>(emptyList())
    private val mutableResults = MutableSharedFlow<Outcome<Unit>>(extraBufferCapacity = 4)
    private val pager = ComicPager(viewModelScope) { page ->
        when (val outcome = source.favorites(page, mutableOrder.value, mutableFolder.value)) {
            is Outcome.Err -> outcome
            is Outcome.Ok -> {
                mutableFolders.value = outcome.value.folders
                Outcome.Ok(outcome.value.page)
            }
        }
    }

    val order: StateFlow<FavoriteOrder> = mutableOrder.asStateFlow()
    val folder: StateFlow<String> = mutableFolder.asStateFlow()
    val folders: StateFlow<List<FavoriteFolder>> = mutableFolders.asStateFlow()
    val items: StateFlow<PagedState> = pager.state

    /** Results of folder and favorite actions. */
    val results: SharedFlow<Outcome<Unit>> = mutableResults.asSharedFlow()

    init {
        pager.refresh()
    }

    fun setOrder(value: FavoriteOrder) {
        if (value == mutableOrder.value) return
        mutableOrder.value = value
        pager.refresh(clear = true)
    }

    fun setFolder(id: String) {
        if (id == mutableFolder.value) return
        mutableFolder.value = id
        pager.refresh(clear = true)
    }

    fun loadMore() = pager.loadMore()

    fun retry() = pager.retry()

    fun refresh() = pager.refresh()

    fun moveTo(albumId: String, folderId: String) = run { source.moveToFolder(listOf(albumId), folderId) }

    fun remove(albumId: String) = run {
        when (val outcome = source.toggleFavorite(albumId, current = true)) {
            is Outcome.Err -> outcome
            is Outcome.Ok -> {
                account.update { it.copy(favoriteCount = it.favoriteCount?.minus(1)?.coerceAtLeast(0)) }
                Outcome.Ok(Unit)
            }
        }
    }

    fun addFolder(name: String) = run { source.addFolder(name) }

    fun renameFolder(id: String, name: String) = run { source.renameFolder(id, name) }

    fun deleteFolder(id: String) = run {
        source.deleteFolder(id).also { if (it is Outcome.Ok && mutableFolder.value == id) mutableFolder.value = "" }
    }

    private fun run(action: suspend () -> Outcome<Unit>) {
        viewModelScope.launch {
            val outcome = action()
            mutableResults.emit(outcome)
            if (outcome is Outcome.Ok) pager.refresh()
        }
    }
}

/** Favorites page; asks to sign in when no account is signed in. */
@Composable
fun FavoritesScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val account = appAccount()
    val snackbar = remember { SnackbarHostState() }
    var managing by rememberSaveable { mutableStateOf(false) }
    ZeroPageFrame(
        title = stringResource(R.string.favorites_title),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        actions = {
            if (account != null) {
                IconButton(onClick = { managing = true }) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Folder.vector(),
                        contentDescription = stringResource(R.string.folders_manage),
                        tint = ZeroTheme.colors.content,
                    )
                }
            }
        },
    ) { padding ->
        if (account == null) {
            SignInPage(padding, SignInFeature.Favorites)
            return@ZeroPageFrame
        }
        val viewModel = appViewModel(key = "favorites:${account.id}") { FavoritesViewModel(accountSource, this.account) }
        FavoritesContent(viewModel, padding, snackbar, managing, onManageDone = { managing = false }, onNavigate = onNavigate)
    }
}

@Composable
private fun FavoritesContent(
    viewModel: FavoritesViewModel,
    padding: PaddingValues,
    snackbar: SnackbarHostState,
    managing: Boolean,
    onManageDone: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
) {
    val order by viewModel.order.collectAsStateWithLifecycle()
    val folder by viewModel.folder.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var actionFor by remember { mutableStateOf<ComicCard?>(null) }
    var moveFor by remember { mutableStateOf<ComicCard?>(null) }
    var removeFor by remember { mutableStateOf<ComicCard?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<FavoriteFolder?>(null) }
    var deleting by remember { mutableStateOf<FavoriteFolder?>(null) }
    LoadMoreEffect(gridState, viewModel::loadMore)

    val doneText = stringResource(R.string.folders_done)
    val failedText = stringResource(R.string.action_failed)
    LaunchedEffect(viewModel) {
        viewModel.results.collect { outcome ->
            val message = when (outcome) {
                is Outcome.Ok -> doneText
                is Outcome.Err -> outcome.message.ifBlank { failedText }
            }
            scope.launch { snackbar.showSnackbar(message) }
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
        TabRow(
            tabs = listOf(stringResource(R.string.favorites_order_added), stringResource(R.string.favorites_order_updated)),
            selectedTabIndex = order.ordinal,
            onTabSelected = { viewModel.setOrder(FavoriteOrder.entries[it]) },
            modifier = Modifier.padding(vertical = 4.dp),
            contentPadding = PaddingValues(horizontal = GridEdge),
        )
        if (folders.isNotEmpty()) {
            val tabs = listOf(stringResource(R.string.folders_all)) + folders.map { it.name }
            TabRow(
                tabs = tabs,
                selectedTabIndex = (folders.indexOfFirst { it.id == folder } + 1).coerceAtLeast(0),
                onTabSelected = { viewModel.setFolder(if (it == 0) "" else folders[it - 1].id) },
                modifier = Modifier.padding(vertical = 4.dp),
                contentPadding = PaddingValues(horizontal = GridEdge),
            )
        }
        LazyVerticalGrid(
            columns = ComicGridCells,
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = GridEdge,
                end = GridEdge,
                top = 8.dp,
                bottom = padding.calculateBottomPadding() + 12.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            pagedComics(
                state = items,
                onOpen = { onNavigate(AppRoute.AlbumDetail(it.id)) },
                onRetry = viewModel::retry,
                onLongPress = { actionFor = it },
            )
        }
    }

    actionFor?.let { comic ->
        ManagedBottomSheet(onDismiss = { actionFor = null }, title = comic.title) {
            ListSection(title = stringResource(R.string.shelf_actions)) {
                if (folders.isNotEmpty()) {
                    ListRow(
                        title = stringResource(R.string.folders_move),
                        onClick = { close { moveFor = comic } },
                    )
                }
                ListRow(
                    title = stringResource(R.string.folders_unfavorite),
                    onClick = { close { removeFor = comic } },
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    moveFor?.let { comic ->
        ManagedBottomSheet(onDismiss = { moveFor = null }, title = stringResource(R.string.folders_pick)) {
            ListSection(title = stringResource(R.string.folders_title)) {
                folders.forEach { target ->
                    ListRow(
                        title = target.name,
                        endActions = {
                            if (target.id == folder) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Ok.vector(),
                                    contentDescription = null,
                                    tint = ZeroTheme.colors.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                        onClick = { close { viewModel.moveTo(comic.id, target.id) } },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    removeFor?.let { comic ->
        ConfirmDialog(
            title = stringResource(R.string.folders_unfavorite),
            message = comic.title,
            onDismiss = { removeFor = null },
            onConfirm = {
                removeFor = null
                viewModel.remove(comic.id)
            },
        )
    }
    if (managing) {
        ManagedBottomSheet(onDismiss = onManageDone, title = stringResource(R.string.folders_manage)) {
            ListSection(title = stringResource(R.string.folders_title)) {
                if (folders.isEmpty()) {
                    ListRow(title = stringResource(R.string.folders_empty))
                }
                folders.forEach { target ->
                    ListRow(
                        title = target.name,
                        endActions = {
                            IconButton(onClick = { renaming = target }, minWidth = 34.dp, minHeight = 34.dp) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Edit.vector(),
                                    contentDescription = stringResource(R.string.folders_rename),
                                    tint = ZeroTheme.colors.contentMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(onClick = { deleting = target }, minWidth = 34.dp, minHeight = 34.dp) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Delete.vector(),
                                    contentDescription = stringResource(R.string.folders_delete),
                                    tint = ZeroTheme.colors.contentMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                }
            }
            TextButton(
                text = stringResource(R.string.folders_add),
                onClick = { adding = true },
                variant = ButtonVariant.Primary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = BlockEdge, vertical = 12.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
    if (adding) {
        NameDialog(
            title = stringResource(R.string.folders_add),
            initial = "",
            label = stringResource(R.string.folders_name),
            onDismiss = { adding = false },
            onConfirm = { name ->
                val clean = name.trim()
                if (clean.isEmpty() || folders.any { it.name == clean }) {
                    false
                } else {
                    viewModel.addFolder(clean)
                    true
                }
            },
        )
    }
    renaming?.let { target ->
        NameDialog(
            title = stringResource(R.string.folders_rename),
            initial = target.name,
            label = stringResource(R.string.folders_name),
            onDismiss = { renaming = null },
            onConfirm = { name ->
                val clean = name.trim()
                if (clean.isEmpty() || folders.any { it.name == clean && it.id != target.id }) {
                    false
                } else {
                    if (clean != target.name) viewModel.renameFolder(target.id, clean)
                    true
                }
            },
        )
    }
    deleting?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.folders_delete),
            message = stringResource(R.string.folders_delete_message, target.name),
            onDismiss = { deleting = null },
            onConfirm = {
                deleting = null
                viewModel.deleteFolder(target.id)
            },
        )
    }
}
