@file:OptIn(ExperimentalComposeUiApi::class)
package com.jmcomiccu.feature.shelf

import androidx.compose.ui.ExperimentalComposeUiApi

import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime

import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.jmcomiccu.data.shelf.ShelfSort
import com.jmcomiccu.data.shelf.sortShelf
import com.jmcomiccu.feature.settings.LocalAppController
import com.jmcomiccu.feature.settings.observe
import top.yukonga.miuix.kmp.icon.symbol.MarkAsRead
import top.yukonga.miuix.kmp.icon.symbol.MoveFile
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import android.text.format.DateUtils
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.platform.ensureDirectory
import io.kazusa.jmcomic.core.platform.writeText
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.R
import com.jmcomiccu.core.vector
import com.jmcomiccu.feature.main.MainTab
import com.jmcomiccu.feature.main.ScrollToTopEffect
import com.jmcomiccu.data.shelf.Bookshelf
import com.jmcomiccu.data.shelf.ShelfAlbum
import com.jmcomiccu.data.shelf.ShelfCheck
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.comic.GridEdge
import com.jmcomiccu.feature.comic.ComicCover
import com.jmcomiccu.feature.comic.ComicGridCells
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.DialogButtons
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextField
import com.zeroui.kit.components.ZeroPage
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Refresh

/** Bookshelf albums by group, with new-chapter badges, sorting, multi-select and an update check. */
@Composable
fun BookshelfScreen(onNavigate: (AppRoute) -> Unit, onBack: (() -> Unit)? = null, bottomPadding: Dp = 0.dp) {
    val container = appContainer()
    val bookshelf = container.bookshelf
    val controller = LocalAppController.current
    val sort = controller.observe { it.shelfSort }
    val shelf by bookshelf.shelf.collectAsStateWithLifecycle()
    val check by bookshelf.check.collectAsStateWithLifecycle()
    val records by container.history.records.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var moving by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    var topRequests by remember { mutableIntStateOf(0) }
    ScrollToTopEffect(MainTab.Shelf) { topRequests++ }
    val selecting = selected.isNotEmpty()
    BackHandler(enabled = selecting) { selected = emptySet() }
    val toggle: (String) -> Unit = { id -> selected = if (id in selected) selected - id else selected + id }

    val defaultName = stringResource(R.string.shelf_default_group)
    val tabs = listOf(stringResource(R.string.shelf_all)) + if (shelf.groups.isEmpty()) emptyList() else listOf(defaultName) + shelf.groups
    val current = tab.coerceIn(0, tabs.lastIndex)
    val group: String? = when {
        current == 0 -> null
        current == 1 -> ""
        else -> shelf.groups.getOrNull(current - 2)
    }
    val lastRead = remember(records) { records.associate { it.albumId to it.updatedAt } }
    val albums = remember(shelf, group, sort, lastRead) { sortShelf(shelf.albumsIn(group), sort, lastRead) }
    LaunchedEffect(shelf) { selected = selected.filterTo(mutableSetOf()) { shelf.album(it) != null } }

    ZeroPageFrame(
        title = if (selecting) stringResource(R.string.downloads_selected, selected.size) else stringResource(R.string.shelf_title),
        onBack = if (selecting) ({ selected = emptySet() }) else onBack,
        bottomInset = bottomPadding,
        topRequests = topRequests,
        onScrollToTop = { gridState.animateScrollToItem(0) },
        actions = {
            if (selecting) {
                ShelfAction(MiuixIcons.Symbol.SelectAll.vector(), R.string.downloads_select_all) {
                    selected = if (albums.all { it.albumId in selected }) emptySet() else albums.map { it.albumId }.toSet()
                }
                if (shelf.albums.any { it.albumId in selected && it.newChapters > 0 }) {
                    ShelfAction(MiuixIcons.Symbol.MarkAsRead.vector(), R.string.shelf_mark_seen) {
                        bookshelf.markSeen(selected)
                        selected = emptySet()
                    }
                }
                if (shelf.groups.isNotEmpty()) {
                    ShelfAction(MiuixIcons.Symbol.MoveFile.vector(), R.string.shelf_move) { moving = true }
                }
                ShelfAction(MiuixIcons.Symbol.Delete.vector(), R.string.shelf_remove) { removing = true }
            } else {
                ShelfAction(MiuixIcons.Symbol.Sort1.vector(), R.string.downloads_sort) { showSort = true }
                IconButton(onClick = bookshelf::checkUpdates, enabled = !check.running && shelf.albums.isNotEmpty()) {
                    if (check.running) {
                        LoadingIndicator(modifier = Modifier.size(22.dp))
                    } else {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Refresh.vector(),
                            contentDescription = stringResource(R.string.shelf_check),
                            tint = ZeroTheme.colors.content,
                        )
                    }
                }
                ShelfAction(MiuixIcons.Symbol.Folder.vector(), R.string.shelf_groups) { onNavigate(AppRoute.ShelfGroups) }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (tabs.size > 1) {
                TabRow(
                    tabs = tabs,
                    selectedTabIndex = current,
                    onTabSelected = {
                        tab = it
                        selected = emptySet()
                    },
                    modifier = Modifier.padding(horizontal = GridEdge, vertical = 4.dp),
                )
            }
            Text(
                text = if (selecting) stringResource(R.string.shelf_select_hint) else statusText(shelf, check),
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                modifier = Modifier.padding(horizontal = GridEdge, vertical = 6.dp),
            )
            if (albums.isEmpty()) {
                StateMessage(
                    message = stringResource(if (shelf.albums.isEmpty()) R.string.shelf_empty else R.string.shelf_group_empty),
                )
                return@Column
            }
            LazyVerticalGrid(
                columns = ComicGridCells,
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = GridEdge,
                    end = GridEdge,
                    top = 4.dp,
                    bottom = padding.calculateBottomPadding() + 12.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(albums, key = { it.albumId }) { album ->
                    ShelfTile(
                        album = album,
                        selected = album.albumId in selected,
                        selecting = selecting,
                        onClick = { if (selecting) toggle(album.albumId) else onNavigate(AppRoute.AlbumDetail(album.albumId)) },
                        onLongPress = { toggle(album.albumId) },
                    )
                }
            }
        }
    }

    if (showSort) {
        ManagedBottomSheet(onDismiss = { showSort = false }, title = stringResource(R.string.downloads_sort)) {
            ListSection(title = stringResource(R.string.downloads_sort)) {
                ShelfSort.entries.forEach { option ->
                    ListRow(
                        title = stringResource(
                            when (option) {
                                ShelfSort.Updates -> R.string.shelf_sort_updates
                                ShelfSort.Added -> R.string.shelf_sort_added
                                ShelfSort.Read -> R.string.shelf_sort_read
                                ShelfSort.Title -> R.string.downloads_sort_title
                            },
                        ),
                        endActions = {
                            if (option == sort) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Ok.vector(),
                                    contentDescription = null,
                                    tint = ZeroTheme.colors.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                        onClick = { close { controller.setShelfSort(option) } },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (moving) {
        ShelfGroupSheet(
            groups = shelf.groups,
            current = selected.map { shelf.album(it)?.group }.distinct().singleOrNull(),
            onDismiss = { moving = false },
            onPick = {
                bookshelf.moveAll(selected, it)
                selected = emptySet()
            },
        )
    }
    if (removing) {
        ConfirmDialog(
            title = stringResource(R.string.shelf_remove),
            message = stringResource(R.string.shelf_remove_selected, selected.size),
            onDismiss = { removing = false },
            onConfirm = {
                removing = false
                bookshelf.removeAll(selected)
                selected = emptySet()
            },
        )
    }
}

@Composable
private fun ShelfAction(icon: ImageVector, label: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(imageVector = icon, contentDescription = stringResource(label), tint = ZeroTheme.colors.content)
    }
}

@Composable
private fun statusText(shelf: Bookshelf, check: ShelfCheck): String = when {
    check.running -> stringResource(R.string.shelf_checking, check.done, check.total)
    shelf.albums.isEmpty() -> stringResource(R.string.shelf_hint)
    shelf.checkedAt == 0L -> stringResource(R.string.shelf_count, shelf.albums.size)
    else -> {
        val now = platformCurrentTimeMillis()
        val time = if (now - shelf.checkedAt < DateUtils.MINUTE_IN_MILLIS) {
            stringResource(R.string.history_just_now)
        } else {
            DateUtils.getRelativeTimeSpanString(shelf.checkedAt, now, DateUtils.MINUTE_IN_MILLIS).toString()
        }
        val updates = if (shelf.updateCount > 0) {
            stringResource(R.string.shelf_updates, shelf.updateCount)
        } else {
            stringResource(R.string.shelf_no_updates)
        }
        stringResource(R.string.shelf_checked, time) + " · " + updates +
            if (check.failed > 0) " · " + stringResource(R.string.shelf_check_failed, check.failed) else ""
    }
}

@Composable
private fun ShelfTile(album: ShelfAlbum, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onLongPress: () -> Unit) {
    val dim by animateFloatAsState(if (selecting && !selected) 0.55f else 1f, label = "shelfDim")
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongPress)
            .padding(bottom = 6.dp)
            .graphicsLayer { alpha = dim },
    ) {
        Box {
            ComicCover(
                album.coverUrl,
                Modifier
                    .fillMaxWidth()
                    .then(if (selected) Modifier.border(2.5.dp, ZeroTheme.colors.accent, RoundedCornerShape(10.dp)) else Modifier),
            )
            if (selecting) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (selected) ZeroTheme.colors.accent else Color.Black.copy(alpha = 0.35f))
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Ok.vector(),
                            contentDescription = null,
                            tint = ZeroTheme.colors.onAccent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            if (album.newChapters > 0) {
                Text(
                    text = stringResource(R.string.shelf_new_badge, album.newChapters),
                    style = ZeroTheme.typography.caption,
                    fontWeight = FontWeight.SemiBold,
                    color = ZeroTheme.colors.onAccent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(ZeroTheme.colors.accent)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = album.title,
            style = ZeroTheme.typography.label,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            text = if (album.chapterCount > 1) {
                stringResource(R.string.shelf_chapters, album.chapterCount)
            } else {
                album.author
            },
            style = ZeroTheme.typography.caption,
            color = ZeroTheme.colors.contentMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Group choice for adding or moving an album; [current] is marked. */
@Composable
fun ShelfGroupSheet(groups: List<String>, current: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val defaultName = stringResource(R.string.shelf_default_group)
    ManagedBottomSheet(onDismiss = onDismiss, title = stringResource(R.string.shelf_pick_group)) {
        ListSection(title = stringResource(R.string.shelf_groups)) {
            (listOf("") + groups).forEach { group ->
                ListRow(
                    title = group.ifEmpty { defaultName },
                    endActions = {
                        if (group == current) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Ok.vector(),
                                contentDescription = null,
                                tint = ZeroTheme.colors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                    onClick = { close { onPick(group) } },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Group list: add, rename, delete and reorder. */
@Composable
fun ShelfGroupsScreen(onBack: () -> Unit) {
    val bookshelf = appContainer().bookshelf
    val shelf by bookshelf.shelf.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportedText = stringResource(R.string.shelf_exported)
    val failedText = stringResource(R.string.shelf_backup_failed)
    val invalidText = stringResource(R.string.shelf_import_invalid)
    val importedFormat = stringResource(R.string.shelf_imported)
    val exporter = object {
        fun launch(fileName: String) {
            scope.launch {
                val path = withContext(Dispatchers.Default) {
                    runCatching {
                        val text = bookshelf.exportJson()
                        val dir = com.jmcomiccu.platform.appContext.filesDir.child("exports").apply { ensureDirectory() }
                        val file = dir.child(fileName)
                        file.writeText(text)
                        file
                    }.getOrNull()
                }
                if (path == null) {
                    context.toast(failedText)
                } else {
                    context.toast(exportedText)
                    com.jmcomiccu.platform.AppEnvironment.shareFile(path.toString())
                }
            }
        }
    }
    val importer = object {
        fun launch(mimeTypes: Array<String>) {
            scope.launch {
                val text = withContext(Dispatchers.Default) {
                    runCatching { com.jmcomiccu.platform.pickDocumentBytes()?.decodeToString() }.getOrNull()
                }
                val added = text?.let(bookshelf::importJson)
                val message = when {
                    text == null -> failedText
                    added == null -> invalidText
                    else -> com.zeroui.kit.formatTemplate(importedFormat, arrayOf(added))
                }
                context.toast(message)
            }
        }
    }

    ZeroPage(
        title = stringResource(R.string.shelf_groups),
        onBack = onBack,
        actions = {
            IconButton(onClick = { adding = true }) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Add.vector(),
                    contentDescription = stringResource(R.string.shelf_group_add),
                    tint = ZeroTheme.colors.content,
                )
            }
        },
    ) {
        item(key = "groups") {
            ListSection(title = stringResource(R.string.shelf_groups)) {
                ListRow(
                    title = stringResource(R.string.shelf_default_group),
                    summary = stringResource(R.string.shelf_count, shelf.albums.count { it.group.isEmpty() }),
                )
                shelf.groups.forEachIndexed { index, group ->
                    ListRow(
                        title = group,
                        summary = stringResource(R.string.shelf_count, shelf.albums.count { it.group == group }),
                        endActions = {
                            GroupButton(MiuixIcons.Symbol.ArrowDown.vector(), R.string.shelf_group_up, index > 0, flip = true) {
                                bookshelf.moveGroup(group, -1)
                            }
                            GroupButton(MiuixIcons.Symbol.ArrowDown.vector(), R.string.shelf_group_down, index < shelf.groups.lastIndex) {
                                bookshelf.moveGroup(group, 1)
                            }
                            GroupButton(MiuixIcons.Symbol.Edit.vector(), R.string.shelf_group_rename, true) { editing = group }
                            GroupButton(MiuixIcons.Symbol.Delete.vector(), R.string.shelf_group_delete, true) { deleting = group }
                        },
                    )
                }
            }
        }
        item(key = "backup") {
            ListSection(title = stringResource(R.string.shelf_backup)) {
                ListRow(
                    title = stringResource(R.string.shelf_export),
                    summary = stringResource(R.string.shelf_export_summary),
                    onClick = { exporter.launch(ShelfBackupFileName) },
                )
                ListRow(
                    title = stringResource(R.string.shelf_import),
                    summary = stringResource(R.string.shelf_import_summary),
                    onClick = { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                )
            }
        }
        item(key = "note") {
            Text(
                text = stringResource(R.string.shelf_groups_note),
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
            )
        }
    }

    if (adding) {
        NameDialog(
            title = stringResource(R.string.shelf_group_add),
            initial = "",
            onDismiss = { adding = false },
            onConfirm = bookshelf::addGroup,
        )
    }
    editing?.let { group ->
        NameDialog(
            title = stringResource(R.string.shelf_group_rename),
            initial = group,
            onDismiss = { editing = null },
            onConfirm = { bookshelf.renameGroup(group, it) },
        )
    }
    deleting?.let { group ->
        ConfirmDialog(
            title = stringResource(R.string.shelf_group_delete),
            message = stringResource(R.string.shelf_group_delete_message, group),
            onDismiss = { deleting = null },
            onConfirm = {
                deleting = null
                bookshelf.deleteGroup(group)
            },
        )
    }
}

@Composable
private fun GroupButton(
    icon: ImageVector,
    label: Int,
    enabled: Boolean,
    flip: Boolean = false,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, minWidth = 34.dp, minHeight = 34.dp) {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(label),
            tint = if (enabled) ZeroTheme.colors.contentMuted else ZeroTheme.colors.contentMuted.copy(alpha = 0.3f),
            modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = if (flip) 180f else 0f },
        )
    }
}

/** Name input dialog; [onConfirm] returns false when the name is rejected. */
@Composable
internal fun NameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    label: String = stringResource(R.string.shelf_group_name),
    invalid: String = stringResource(R.string.shelf_group_invalid),
    onConfirm: (String) -> Boolean,
) {
    val name = rememberTextFieldState(initial)
    var rejected by rememberSaveable { mutableStateOf(false) }
    ManagedDialog(
        onDismiss = onDismiss,
        title = title,
        summary = if (rejected) invalid else null,
    ) {
        TextField(
            state = name,
            label = label,
            useLabelAsPlaceholder = true,
            lineLimits = TextFieldLineLimits.SingleLine,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        DialogButtons(
            confirmText = stringResource(R.string.ok),
            onConfirm = {
                if (onConfirm(name.text.toString())) close() else rejected = true
            },
            onCancel = { close() },
            confirmEnabled = name.text.isNotBlank(),
        )
    }
}
private const val ShelfBackupFileName = "jmcomiccu-bookshelf.json"
