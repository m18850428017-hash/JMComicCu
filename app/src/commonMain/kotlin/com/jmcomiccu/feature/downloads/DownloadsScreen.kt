@file:OptIn(ExperimentalComposeUiApi::class)
package com.jmcomiccu.feature.downloads

import androidx.compose.ui.ExperimentalComposeUiApi

import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.state.ToggleableState
import com.jmcomiccu.core.readableListPadding
import com.jmcomiccu.data.download.DownloadSort
import com.jmcomiccu.data.download.isReadToEnd
import com.jmcomiccu.data.download.sortDownloads
import com.zeroui.kit.components.Checkbox
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import android.text.format.Formatter
import io.kazusa.jmcomic.core.platform.child
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.R
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.core.vector
import com.jmcomiccu.data.download.AlbumDownload
import com.jmcomiccu.data.download.ChapterDownload
import com.jmcomiccu.data.download.DownloadRepository
import com.jmcomiccu.data.download.DownloadStatus
import com.jmcomiccu.data.download.ExportTarget
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.comic.ComicCover
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.settings.LocalAppController
import com.jmcomiccu.feature.settings.observe
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.DropdownPreference
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.LinearProgressIndicator
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.ZeroPage
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Save
import top.yukonga.miuix.kmp.icon.symbol.Settings

/** Albums with downloaded or queued chapters, with storage use, sorting and multi-select. */
@Composable
fun DownloadsScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val container = appContainer()
    val downloads = container.downloads
    val controller = LocalAppController.current
    val prefs = controller.observe { it.download }
    val albums by downloads.albums.collectAsStateWithLifecycle()
    val records by container.history.records.collectAsStateWithLifecycle()
    val waiting = albums.any { it.waiting }
    val resumable = albums.any { it.pausedCount > 0 }
    val blocked by downloads.waitingForNetwork.collectAsStateWithLifecycle()
    var sizes by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var free by remember { mutableLongStateOf(0L) }
    val doneTotal = albums.sumOf { it.doneCount }
    LaunchedEffect(albums.size, doneTotal) {
        sizes = downloads.albumSizes()
        free = downloads.freeBytes()
    }
    val sorted = remember(albums, prefs.sort, sizes) { sortDownloads(albums, prefs.sort, sizes) }
    val finished = remember(albums, records) {
        albums.filter { album -> isReadToEnd(album, records.firstOrNull { it.albumId == album.albumId }) }
    }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val selecting = selected.isNotEmpty()
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmClean by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    BackHandler(enabled = selecting) { selected = emptySet() }
    LaunchedEffect(albums) { selected = selected.filterTo(mutableSetOf()) { id -> albums.any { it.albumId == id } } }
    val toggle: (String) -> Unit = { id -> selected = if (id in selected) selected - id else selected + id }

    ZeroPageFrame(
        title = if (selecting) stringResource(R.string.downloads_selected, selected.size) else stringResource(R.string.downloads_title),
        onBack = if (selecting) ({ selected = emptySet() }) else onBack,
        actions = {
            if (selecting) {
                TopAction(MiuixIcons.Symbol.SelectAll.vector(), R.string.downloads_select_all) {
                    selected = if (selected.size == albums.size) emptySet() else albums.map { it.albumId }.toSet()
                }
                val chosen = albums.filter { it.albumId in selected }
                if (chosen.any { it.waiting }) {
                    TopAction(MiuixIcons.Symbol.Pause.vector(), R.string.downloads_pause) { chosen.forEach { downloads.pause(it.albumId) } }
                } else if (chosen.any { it.pausedCount > 0 }) {
                    TopAction(MiuixIcons.Symbol.Play.vector(), R.string.downloads_resume) { chosen.forEach { downloads.resume(it.albumId) } }
                }
                TopAction(MiuixIcons.Symbol.Delete.vector(), R.string.downloads_delete) { confirmDelete = true }
            } else {
                TopAction(MiuixIcons.Symbol.Settings.vector(), R.string.download_settings) { onNavigate(AppRoute.DownloadSettings) }
                if (waiting || resumable) {
                    TopAction(
                        if (waiting) MiuixIcons.Symbol.Pause.vector() else MiuixIcons.Symbol.Play.vector(),
                        if (waiting) R.string.downloads_pause_all else R.string.downloads_resume_all,
                    ) { if (waiting) downloads.pauseAll() else downloads.resumeAll() }
                }
            }
        },
    ) { padding ->
        if (albums.isEmpty()) {
            StateMessage(
                message = stringResource(R.string.downloads_empty),
                modifier = Modifier.padding(top = padding.calculateTopPadding()),
            )
            return@ZeroPageFrame
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = readableListPadding(
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 12.dp,
            ),
        ) {
            item(key = "storage") {
                StorageCard(
                    used = sizes.values.sum(),
                    free = free,
                    count = albums.size,
                    sort = prefs.sort,
                    finished = finished.size,
                    onSort = { showSort = true },
                    onClean = { confirmClean = true },
                )
            }
            if (blocked) {
                item(key = "blocked") {
                    Text(
                        text = stringResource(R.string.downloads_waiting_wifi_note),
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.accent,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp),
                    )
                }
            }
            if (!selecting) {
                item(key = "hint") {
                    Text(
                        text = stringResource(R.string.downloads_select_hint),
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.contentMuted,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp),
                    )
                }
            }
            items(sorted, key = { it.albumId }) { album ->
                AlbumRow(
                    album = album,
                    downloads = downloads,
                    bytes = sizes[album.albumId] ?: 0L,
                    selected = album.albumId in selected,
                    selecting = selecting,
                    onClick = {
                        if (selecting) toggle(album.albumId) else onNavigate(AppRoute.DownloadAlbum(album.albumId))
                    },
                    onLongPress = { toggle(album.albumId) },
                )
            }
        }
    }

    if (showSort) {
        ManagedBottomSheet(onDismiss = { showSort = false }, title = stringResource(R.string.downloads_sort)) {
            ListSection(title = stringResource(R.string.downloads_sort)) {
                DownloadSort.entries.forEach { sort ->
                    ListRow(
                        title = sortLabel(sort),
                        endActions = {
                            if (sort == prefs.sort) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Ok.vector(),
                                    contentDescription = null,
                                    tint = ZeroTheme.colors.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                        onClick = { close { controller.setDownloadPrefs(prefs.copy(sort = sort)) } },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.downloads_delete),
            message = stringResource(R.string.downloads_delete_selected, selected.size),
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                selected.forEach { downloads.delete(it) }
                selected = emptySet()
            },
        )
    }
    if (confirmClean) {
        ConfirmDialog(
            title = stringResource(R.string.downloads_clean),
            message = stringResource(R.string.downloads_clean_message, finished.size),
            onDismiss = { confirmClean = false },
            onConfirm = {
                confirmClean = false
                finished.forEach { downloads.delete(it.albumId) }
            },
        )
    }
}

/** Space used by downloads, the free space left, and the sort and cleanup actions. */
@Composable
private fun StorageCard(
    used: Long,
    free: Long,
    count: Int,
    sort: DownloadSort,
    finished: Int,
    onSort: () -> Unit,
    onClean: () -> Unit,
) {
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = Formatter.formatShortFileSize(context, used),
                style = ZeroTheme.typography.title,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.downloads_storage_albums, count),
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                modifier = Modifier.padding(start = 8.dp, bottom = 3.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        val total = used + free
        LinearProgressIndicator(
            progress = if (total > 0) (used.toFloat() / total).coerceIn(0.02f, 1f) else 0f,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.downloads_storage_free, Formatter.formatShortFileSize(context, free)),
            style = ZeroTheme.typography.caption,
            color = ZeroTheme.colors.contentMuted,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CardChip(MiuixIcons.Symbol.Sort1.vector(), sortLabel(sort), enabled = true, onClick = onSort)
            CardChip(
                MiuixIcons.Symbol.Clear.vector(),
                if (finished > 0) stringResource(R.string.downloads_clean_count, finished) else stringResource(R.string.downloads_clean),
                enabled = finished > 0,
                onClick = onClean,
            )
        }
    }
}

@Composable
private fun CardChip(icon: ImageVector, text: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ZeroTheme.colors.content.copy(alpha = 0.05f))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = ZeroTheme.colors.content, modifier = Modifier.size(16.dp))
        Text(text = text, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.content)
    }
}

@Composable
private fun TopAction(icon: ImageVector, label: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(imageVector = icon, contentDescription = stringResource(label), tint = ZeroTheme.colors.content)
    }
}

@Composable
private fun sortLabel(sort: DownloadSort): String = stringResource(
    when (sort) {
        DownloadSort.Recent -> R.string.downloads_sort_recent
        DownloadSort.Added -> R.string.downloads_sort_added
        DownloadSort.Size -> R.string.downloads_sort_size
        DownloadSort.Title -> R.string.downloads_sort_title
    },
)

@Composable
private fun AlbumRow(
    album: AlbumDownload,
    downloads: DownloadRepository,
    bytes: Long,
    selected: Boolean,
    selecting: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    val running = album.chapters.firstOrNull { it.status == DownloadStatus.Running }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        color = if (selected) ZeroTheme.colors.accentContainer else Color.Unspecified,
        onClick = onClick,
        onLongPress = onLongPress,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ComicCover(coverUrl(downloads, album), Modifier.width(56.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = album.title,
                    style = ZeroTheme.typography.label,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = albumSummary(album, bytes),
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                    maxLines = 1,
                )
                Text(
                    text = albumStatus(album),
                    style = ZeroTheme.typography.caption,
                    color = if (album.failed && !album.waiting) ZeroTheme.colors.danger else ZeroTheme.colors.accent,
                    maxLines = 1,
                )
                if (running != null && running.total > 0) {
                    LinearProgressIndicator(
                        progress = running.done.toFloat() / running.total,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    )
                }
            }
            when {
                selecting -> Checkbox(
                    state = if (selected) ToggleableState.On else ToggleableState.Off,
                    onClick = onClick,
                )
                album.waiting -> StateButton(MiuixIcons.Symbol.Pause.vector(), R.string.downloads_pause) {
                    downloads.pause(album.albumId)
                }
                album.pausedCount > 0 -> StateButton(MiuixIcons.Symbol.Play.vector(), R.string.downloads_resume) {
                    downloads.resume(album.albumId)
                }
            }
        }
    }
}

/** Chapters of one downloaded album. */
@Composable
fun DownloadAlbumScreen(albumId: String, onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val downloads = appContainer().downloads
    val albums by downloads.albums.collectAsStateWithLifecycle()
    val album = albums.firstOrNull { it.albumId == albumId }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var pendingChapter by rememberSaveable { mutableStateOf<String?>(null) }
    var showExport by rememberSaveable { mutableStateOf(false) }
    val exporter = appContainer().exporter
    val exportProgress by exporter.progress.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val exportedFormat = stringResource(R.string.export_done)
    val exportFailed = stringResource(R.string.export_failed)
    LaunchedEffect(exporter) {
        exporter.results.collect { outcome ->
            val message = when (outcome) {
                is Outcome.Ok -> {
                    val baseName = DownloadRepository.exportName(album?.title?.ifBlank { "JM$albumId" } ?: "JM$albumId")
                    val zipPath = com.jmcomiccu.platform.appContext.filesDir.child("exports").child("$baseName.zip").toString()
                    com.jmcomiccu.platform.AppEnvironment.shareFile(zipPath)
                    com.zeroui.kit.formatTemplate(exportedFormat, arrayOf(outcome.value))
                }
                is Outcome.Err -> outcome.message.ifBlank { exportFailed }
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    val exportsRoot = com.jmcomiccu.platform.appContext.filesDir.child("exports")
    val exportNote = com.jmcomiccu.platform.appContext.filesDir.child("exports")
    fun startExport(zip: Boolean) {
        val baseName = DownloadRepository.exportName(album?.title?.ifBlank { "JM$albumId" } ?: "JM$albumId")
        val target = if (zip) {
            ExportTarget.Zip(exportsRoot.child("$baseName.zip").toString())
        } else {
            ExportTarget.Folder(exportsRoot.child(baseName).toString())
        }
        exporter.export(albumId, target)
    }

    LaunchedEffect(album == null) { if (album == null) onBack() }
    if (album == null) return
    val size = rememberAlbumBytes(downloads, album)
    val exporting = exportProgress

    ZeroPage(
        title = "JM$albumId",
        onBack = onBack,
        actions = {
            IconButton(onClick = { showExport = true }, enabled = album.doneCount > 0 && exporting == null) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Save.vector(),
                    contentDescription = stringResource(R.string.export_title),
                    tint = ZeroTheme.colors.content,
                )
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Delete.vector(),
                    contentDescription = stringResource(R.string.downloads_delete),
                    tint = ZeroTheme.colors.content,
                )
            }
        },
    ) {
        item(key = "summary") {
            ListCard(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                ListRow(
                    title = album.title,
                    summary = albumSummary(album, size),
                    startAction = {
                        ComicCover(coverUrl(downloads, album), Modifier.width(44.dp))
                    },
                    endActions = {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Info.vector(),
                            contentDescription = stringResource(R.string.downloads_open_detail),
                            tint = ZeroTheme.colors.contentMuted,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = { onNavigate(AppRoute.AlbumDetail(album.albumId)) },
                )
                if (exporting != null && exporting.albumId == album.albumId) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            text = stringResource(R.string.export_running, exporting.done, exporting.total),
                            style = ZeroTheme.typography.caption,
                            color = ZeroTheme.colors.accent,
                        )
                        LinearProgressIndicator(
                            progress = if (exporting.total > 0) exporting.done.toFloat() / exporting.total else 0f,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                    }
                }
            }
        }
        item(key = "chapters") {
            ListSection(title = stringResource(R.string.downloads_chapters)) {
                album.chapters.forEach { chapter ->
                    ChapterRow(
                        album = album,
                        chapter = chapter,
                        onRead = { onNavigate(AppRoute.Reader(album.albumId, chapter.chapterId)) },
                        onPause = { downloads.pause(album.albumId, chapter.chapterId) },
                        onResume = { downloads.resume(album.albumId, chapter.chapterId) },
                        onDelete = { pendingChapter = chapter.chapterId },
                    )
                }
            }
        }
        item(key = "note") {
            Text(
                text = stringResource(R.string.downloads_note),
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
            )
        }
    }

    if (showExport) {
        ManagedBottomSheet(onDismiss = { showExport = false }, title = stringResource(R.string.export_title)) {
            ListSection(title = stringResource(R.string.export_done_chapters, album.doneCount)) {
                ListRow(
                    title = stringResource(R.string.export_folder),
                    summary = stringResource(R.string.export_folder_summary),
                    onClick = { close { startExport(zip = false) } },
                )
                ListRow(
                    title = stringResource(R.string.export_zip),
                    summary = stringResource(R.string.export_zip_summary),
                    onClick = { close { startExport(zip = true) } },
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.downloads_delete),
            message = stringResource(R.string.downloads_delete_album, album.title),
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                downloads.delete(album.albumId)
            },
        )
    }
    pendingChapter?.let { chapterId ->
        val chapter = album.chapter(chapterId)
        ConfirmDialog(
            title = stringResource(R.string.downloads_delete),
            message = stringResource(R.string.downloads_delete_chapter, chapter?.let { chapterTitle(album, it) }.orEmpty()),
            onDismiss = { pendingChapter = null },
            onConfirm = {
                pendingChapter = null
                downloads.delete(album.albumId, setOf(chapterId))
            },
        )
    }
}

@Composable
private fun ChapterRow(
    album: AlbumDownload,
    chapter: ChapterDownload,
    onRead: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
) {
    val done = chapter.status == DownloadStatus.Done
    ListRow(
        title = chapterTitle(album, chapter),
        summary = chapterStatus(chapter),
        bottomAction = if (chapter.status == DownloadStatus.Running && chapter.total > 0) {
            { LinearProgressIndicator(progress = chapter.done.toFloat() / chapter.total, modifier = Modifier.fillMaxWidth()) }
        } else {
            null
        },
        endActions = {
            when (chapter.status) {
                DownloadStatus.Queued, DownloadStatus.Running ->
                    StateButton(MiuixIcons.Symbol.Pause.vector(), R.string.downloads_pause, onPause)
                DownloadStatus.Paused -> StateButton(MiuixIcons.Symbol.Play.vector(), R.string.downloads_resume, onResume)
                DownloadStatus.Failed -> StateButton(MiuixIcons.Symbol.Refresh.vector(), R.string.retry, onResume)
                DownloadStatus.Done -> Unit
            }
            StateButton(MiuixIcons.Symbol.Delete.vector(), R.string.downloads_delete, onDelete)
        },
        onClick = if (done) onRead else null,
    )
}

@Composable
private fun StateButton(icon: ImageVector, label: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, minWidth = 36.dp, minHeight = 36.dp) {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(label),
            tint = ZeroTheme.colors.contentMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun rememberAlbumBytes(downloads: DownloadRepository, album: AlbumDownload): Long {
    var bytes by remember(album.albumId) { mutableLongStateOf(0L) }
    LaunchedEffect(album.albumId, album.doneCount, album.chapters.size) {
        bytes = downloads.albumBytes(album.albumId)
    }
    return bytes
}

private fun coverUrl(downloads: DownloadRepository, album: AlbumDownload): String =
    downloads.coverFile(album.albumId)?.let { "file://" + it.toString() } ?: album.coverUrl

@Composable
private fun albumSummary(album: AlbumDownload, bytes: Long): String {
    val size = Formatter.formatShortFileSize(bytes)
    return stringResource(R.string.downloads_album_summary, album.doneCount, album.chapters.size, size)
}

@Composable
private fun albumStatus(album: AlbumDownload): String {
    val running = album.chapters.firstOrNull { it.status == DownloadStatus.Running }
    return when {
        running != null -> chapterStatus(running)
        album.waiting -> stringResource(R.string.downloads_queued)
        album.failed -> stringResource(R.string.downloads_failed)
        album.pausedCount > 0 -> stringResource(R.string.downloads_paused)
        else -> stringResource(R.string.downloads_done_all)
    }
}

@Composable
private fun chapterTitle(album: AlbumDownload, chapter: ChapterDownload): String {
    if (!album.multiChapter) return stringResource(R.string.downloads_whole)
    val number = stringResource(R.string.chapter_number, chapter.number)
    return chapter.name?.takeIf { it.isNotBlank() }?.let { "$number $it" } ?: number
}

@Composable
private fun chapterStatus(chapter: ChapterDownload): String = when (chapter.status) {
    DownloadStatus.Queued -> stringResource(R.string.downloads_queued)
    DownloadStatus.Running -> if (chapter.total > 0) {
        stringResource(R.string.downloads_running, chapter.done, chapter.total)
    } else {
        stringResource(R.string.downloads_preparing)
    }
    DownloadStatus.Paused -> stringResource(R.string.downloads_paused)
    DownloadStatus.Failed -> chapter.error?.takeIf { it.isNotBlank() }
        ?.let { stringResource(R.string.downloads_failed_reason, it) }
        ?: stringResource(R.string.downloads_failed)
    DownloadStatus.Done -> stringResource(R.string.downloads_done, chapter.total)
}

/** Page concurrency and the Wi-Fi only option of downloads. */
@Composable
fun DownloadSettingsScreen(onBack: () -> Unit) {
    val controller = LocalAppController.current
    val prefs = controller.observe { it.download }
    ZeroPage(title = stringResource(R.string.download_settings), onBack = onBack) {
        item(key = "settings") {
            ListSection(title = stringResource(R.string.downloads_title)) {
                DropdownPreference(
                    title = stringResource(R.string.download_concurrency),
                    summary = stringResource(R.string.download_concurrency_summary),
                    items = ConcurrencyChoices.map { it.toString() },
                    selectedIndex = ConcurrencyChoices.indexOf(prefs.concurrency).coerceAtLeast(0),
                    onSelectedIndexChange = { controller.setDownloadPrefs(prefs.copy(concurrency = ConcurrencyChoices[it])) },
                )
                SwitchPreference(
                    title = stringResource(R.string.download_wifi_only),
                    summary = stringResource(R.string.download_wifi_only_summary),
                    checked = prefs.wifiOnly,
                    onCheckedChange = { controller.setDownloadPrefs(prefs.copy(wifiOnly = it)) },
                )
            }
        }
    }
}

/** Page counts offered for parallel downloading. */
private val ConcurrencyChoices = listOf(1, 2, 3, 4, 6, 8)
