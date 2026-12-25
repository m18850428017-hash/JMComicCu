package com.jmcomiccu.feature.detail

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.comic.ComicDetail
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.core.ExpandedWidth
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.jmcomiccu.data.ReadingRecord
import com.jmcomiccu.data.download.AlbumDownload
import com.jmcomiccu.data.download.DownloadStatus
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.data.stats.ReadingLog
import com.jmcomiccu.feature.stats.durationText
import com.jmcomiccu.feature.account.LoginDialog
import com.jmcomiccu.feature.comic.DetailBodySkeleton
import com.jmcomiccu.feature.comic.DetailSkeleton
import com.jmcomiccu.feature.comic.ComicCover
import com.jmcomiccu.feature.comic.ComicRowTile
import com.jmcomiccu.feature.comic.HeroFlight
import com.jmcomiccu.feature.comic.HeroPage
import com.jmcomiccu.feature.comic.LocalCoverHero
import com.jmcomiccu.feature.comic.heroTarget
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.TagFlow
import com.jmcomiccu.feature.comic.errorText
import com.jmcomiccu.feature.shelf.ShelfGroupSheet
import com.jmcomiccu.feature.community.CommentsPreview
import com.jmcomiccu.navigation.AppRoute
import com.kyant.shapes.RoundedRectangle
import com.zeroui.kit.components.ArrowPreference
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AddBookmark
import top.yukonga.miuix.kmp.icon.symbol.Bookmarked
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Read
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.LikeSelected
import com.jmcomiccu.data.together.ReadingSpot
import com.jmcomiccu.data.together.RoomBook
import com.jmcomiccu.feature.together.TogetherSheet
import com.jmcomiccu.feature.together.rememberOpenRoomBook

private const val CollapsedChapterRows = 3

/** Stage at which every section of the album page is shown; earlier stages add one group per frame. */
private const val FullStage = 3
private const val CollapsedDescriptionLines = 3
private val PageMargin = 16.dp
private val ChapterGap = 8.dp
private val ChapterMinWidth = 76.dp
private val ChapterHeight = 44.dp
private const val SidePaneFraction = 0.42f
private val SidePaneMaxWidth = 460.dp

/** Album detail: header, description, tags, chapters and related albums. */
@Composable
fun DetailScreen(albumId: String, onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel(key = "detail:$albumId") {
        DetailViewModel(comics, accountSource, account, history, albumId, taste)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    var showLogin by rememberSaveable { mutableStateOf(false) }
    if (showLogin) LoginDialog(onDismiss = { showLogin = false })
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val addedText = stringResource(R.string.detail_favorite_added)
    val removedText = stringResource(R.string.detail_favorite_removed)
    val likedText = stringResource(R.string.detail_liked)
    val failedText = stringResource(R.string.load_failed)
    val container = appContainer()
    val downloads = container.downloads
    val bookshelf = container.bookshelf
    val shelf by bookshelf.shelf.collectAsStateWithLifecycle()
    val onShelf = shelf.album(albumId) != null
    var pickGroup by rememberSaveable { mutableStateOf(false) }
    val shelfAddedText = stringResource(R.string.shelf_added)
    val shelfRemovedText = stringResource(R.string.shelf_removed)
    LaunchedEffect(state.detail) { state.detail?.let(bookshelf::seen) }
    val addToShelf: (ComicDetail, String) -> Unit = { detail, group ->
        bookshelf.add(detail, group)
        viewModel.collected()
        scope.launch { snackbar.showSnackbar(shelfAddedText) }
    }
    val downloadList by downloads.albums.collectAsStateWithLifecycle()
    val download = downloadList.firstOrNull { it.albumId == albumId }
    var showDownload by rememberSaveable { mutableStateOf(false) }
    var tagAction by rememberSaveable { mutableStateOf<String?>(null) }
    val tagAddedText = stringResource(R.string.tags_added)
    val context = LocalContext.current
    val queuedText = stringResource(R.string.download_added)
    val copiedText = stringResource(R.string.detail_id_copied)
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val startDownload: (ComicDetail, List<ComicChapter>) -> Unit = { detail, chapters ->
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        downloads.enqueue(detail, chapters)
        viewModel.collected()
        scope.launch { snackbar.showSnackbar(queuedText) }
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { event ->
            when (event) {
                DetailEvent.LoginRequired -> showLogin = true
                is DetailEvent.Favorite -> snackbar.showSnackbar(if (event.added) addedText else removedText)
                DetailEvent.Liked -> snackbar.showSnackbar(likedText)
                is DetailEvent.Failed -> snackbar.showSnackbar(event.message.ifBlank { failedText })
            }
        }
    }

    var showTogether by rememberSaveable { mutableStateOf(false) }
    var showMore by rememberSaveable { mutableStateOf(false) }
    val hero = LocalCoverHero.current
    val opened = remember(albumId) { hero.flight?.takeIf { it.albumId == albumId } }

    HeroPage {
        ZeroPageFrame(
            title = "JM$albumId",
            onBack = onBack,
            snackbarHost = { SnackbarHost(snackbar) },
            actions = {
                val loaded = state.detail
                if (loaded != null) {
                    IconButton(onClick = { showMore = true }) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.More.vector(),
                            contentDescription = stringResource(R.string.detail_more),
                            tint = ZeroTheme.colors.content,
                        )
                    }
                    IconButton(
                        onClick = {
                            when {
                                onShelf -> {
                                    bookshelf.remove(albumId)
                                    scope.launch { snackbar.showSnackbar(shelfRemovedText) }
                                }
                                shelf.groups.isEmpty() -> addToShelf(loaded, "")
                                else -> pickGroup = true
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (onShelf) MiuixIcons.Symbol.Bookmarked.vector() else MiuixIcons.Symbol.AddBookmark.vector(),
                            contentDescription = stringResource(if (onShelf) R.string.shelf_remove else R.string.shelf_add),
                            tint = if (onShelf) ZeroTheme.colors.accent else ZeroTheme.colors.content,
                        )
                    }
                }
            },
        ) { padding ->
            val flying = opened != null && hero.hides(albumId)
            val detail = state.detail.takeUnless { flying }
            when {
                detail != null -> DetailContent(
                    detail = detail,
                    state = state,
                    progress = progress,
                    padding = padding,
                    onNavigate = onNavigate,
                    onFavorite = viewModel::toggleFavorite,
                    onLike = viewModel::like,
                    download = download,
                    onDownload = {
                        when {
                            detail.chapters.size > 1 -> showDownload = true
                            download == null -> startDownload(detail, detail.chapters)
                            else -> onNavigate(AppRoute.DownloadAlbum(albumId))
                        }
                    },
                    onTagLongPress = { tagAction = it },
                    onCopyId = {
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("JM", "JM$albumId"))
                        scope.launch { snackbar.showSnackbar(copiedText) }
                    },
                    placeholderCover = opened?.coverUrl,
                    staged = opened != null,
                )
                state.loading || flying -> if (opened != null) LoadingHeader(albumId, opened, padding) else DetailSkeleton(padding)
                else -> StateMessage(
                    message = errorText(state.error),
                    modifier = Modifier.padding(top = padding.calculateTopPadding()),
                    onRetry = viewModel::retry,
                )
            }
        }
    }
    val detail = state.detail
    if (pickGroup && detail != null) {
        ShelfGroupSheet(
            groups = shelf.groups,
            current = null,
            onDismiss = { pickGroup = false },
            onPick = { addToShelf(detail, it) },
        )
    }
    tagAction?.let { tag ->
        ManagedBottomSheet(onDismiss = { tagAction = null }, title = tag) {
            ListSection(title = stringResource(R.string.shelf_actions)) {
                ListRow(
                    title = stringResource(R.string.tags_search),
                    onClick = { close { onNavigate(AppRoute.Search(tag)) } },
                )
                ListRow(
                    title = stringResource(R.string.tags_favorite),
                    onClick = {
                        close {
                            if (container.account.account.value == null) {
                                showLogin = true
                            } else {
                                scope.launch {
                                    val message = when (val outcome = container.accountSource.updateTagFavorites(listOf(tag), add = true)) {
                                        is Outcome.Ok -> tagAddedText
                                        is Outcome.Err -> outcome.message.ifBlank { failedText }
                                    }
                                    snackbar.showSnackbar(message)
                                }
                            }
                        }
                    },
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (showMore && detail != null) {
        AlbumMoreSheet(
            albumId = albumId,
            title = detail.title,
            onDismiss = { showMore = false },
            onLoginRequired = { showLogin = true },
            onTogether = { showTogether = true },
            onMessage = { message -> scope.launch { snackbar.showSnackbar(message.ifBlank { failedText }) } },
        )
    }
    if (showTogether && detail != null) {
        val chapterId = progress?.chapterId ?: detail.chapters.firstOrNull()?.id
        TogetherSheet(
            onDismiss = { showTogether = false },
            book = chapterId?.let { RoomBook(albumId, detail.title, it) },
            spot = chapterId?.let { ReadingSpot(it, progress?.takeIf { record -> record.chapterId == it }?.page ?: 0) },
            chapters = detail.chapters,
            cover = detail.coverUrl,
            onOpen = rememberOpenRoomBook(),
        )
    }
    if (showDownload && detail != null) {
        DownloadChaptersSheet(
            chapters = detail.chapters,
            download = download,
            onDismiss = { showDownload = false },
            onConfirm = { startDownload(detail, it) },
        )
    }
}

@Composable
private fun DetailContent(
    detail: ComicDetail,
    state: DetailUiState,
    progress: ReadingRecord?,
    padding: PaddingValues,
    onNavigate: (AppRoute) -> Unit,
    onFavorite: () -> Unit,
    onLike: () -> Unit,
    download: AlbumDownload?,
    onDownload: () -> Unit,
    onTagLongPress: (String) -> Unit,
    onCopyId: () -> Unit,
    placeholderCover: String?,
    staged: Boolean,
) {
    var stage by remember { mutableIntStateOf(if (staged) 0 else FullStage) }
    LaunchedEffect(Unit) {
        while (stage < FullStage) {
            withFrameNanos { }
            stage++
        }
    }
    var showAllChapters by rememberSaveable { mutableStateOf(false) }
    var descending by rememberSaveable { mutableStateOf(false) }
    var pickFrom by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    val search: (String) -> Unit = { onNavigate(AppRoute.Search(it)) }
    val read: (ComicChapter) -> Unit = { onNavigate(AppRoute.Reader(detail.id, it.id)) }
    val resumeChapter = progress?.let { record -> detail.chapters.firstOrNull { it.id == record.chapterId } }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val twoPane = maxWidth >= ExpandedWidth
        val sideWidth = if (twoPane) (maxWidth * SidePaneFraction).coerceAtMost(SidePaneMaxWidth) else maxWidth
        val columns = chapterColumns(if (twoPane) maxWidth - sideWidth else maxWidth)
        val ordered = if (descending) detail.chapters.asReversed() else detail.chapters
        val visible = if (showAllChapters) ordered else ordered.take(columns * CollapsedChapterRows)
        val listPadding = PaddingValues(
            top = padding.calculateTopPadding() + 8.dp,
            bottom = padding.calculateBottomPadding() + 24.dp,
        )

        val headerItems: LazyListScope.() -> Unit = {
            item(key = "header") { DetailHeader(detail, onAuthor = search, onTag = search, onTagLongPress = onTagLongPress, placeholderCover = placeholderCover) }
            if (stage >= 1) item(key = "actions") {
                val start: () -> Unit = { detail.chapters.firstOrNull()?.let(read) }
                DetailActions(
                    detail = detail,
                    state = state,
                    progress = progress,
                    resumeChapter = resumeChapter,
                    download = download,
                    onRead = { if (resumeChapter != null) read(resumeChapter) else start() },
                    onRestart = start,
                    onFavorite = onFavorite,
                    onLike = onLike,
                    onDownload = onDownload,
                )
            }
            if (stage >= 1 && detail.description.isNotEmpty()) {
                item(key = "description") { DescriptionCard(detail.description) }
            }
            if (stage >= 1) item(key = "comments") {
                CommentsPreview(
                    albumId = detail.id,
                    count = detail.commentCount,
                    onOpen = { onNavigate(AppRoute.Comments(detail.id, detail.title)) },
                    onCompose = { onNavigate(AppRoute.Comments(detail.id, detail.title, compose = true)) },
                )
            }
        }
        val chapterItems: LazyListScope.() -> Unit = {
            if (stage >= 2 && detail.chapters.size > 1) {
                item(key = "chaptersTitle") {
                    ChapterHeader(
                        count = detail.chapters.size,
                        descending = descending,
                        onToggleOrder = { descending = !descending },
                    )
                }
                val rows = visible.chunked(columns)
                items(rows.size, key = { "chapters:$it:$descending" }) { index ->
                    ChapterRow(rows[index], columns, currentId = resumeChapter?.id, onClick = read)
                }
                if (!showAllChapters && detail.chapters.size > visible.size) {
                    item(key = "chaptersMore") {
                        TextButton(
                            text = stringResource(R.string.detail_show_all_chapters, detail.chapters.size),
                            onClick = { showAllChapters = true },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 4.dp),
                        )
                    }
                }
            }
        }
        val infoItems: LazyListScope.() -> Unit = infoItems@{
            if (stage < FullStage) return@infoItems
            item(key = "info") {
                DetailInfo(
                    detail = detail,
                    onValues = { title, values -> if (values.size == 1) search(values.first()) else pickFrom = title to values },
                    onCopyId = onCopyId,
                )
            }
            if (detail.related.isNotEmpty()) {
                item(key = "related") {
                    SectionTitle(text = stringResource(R.string.detail_related))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = PageMargin),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(detail.related, key = { it.id }) { comic ->
                            ComicRowTile(comic, onClick = { onNavigate(AppRoute.AlbumDetail(comic.id)) })
                        }
                    }
                }
            }
        }

        if (twoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                LazyColumn(modifier = Modifier.width(sideWidth).fillMaxHeight(), contentPadding = listPadding) {
                    headerItems()
                }
                LazyColumn(modifier = Modifier.weight(1f).fillMaxHeight(), contentPadding = listPadding) {
                    chapterItems()
                    infoItems()
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = listPadding) {
                headerItems()
                chapterItems()
                infoItems()
            }
        }
    }
    pickFrom?.let { (title, values) ->
        ManagedBottomSheet(onDismiss = { pickFrom = null }, title = title) {
            ListCard(modifier = Modifier.padding(horizontal = PageMargin)) {
                values.forEach { value ->
                    ArrowPreference(title = value, onClick = { close { pickFrom = null; search(value) } })
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Number of chapter tiles per row for a content width. */
internal fun chapterColumns(width: Dp): Int {
    val usable = width - PageMargin * 2 + ChapterGap
    return (usable / (ChapterMinWidth + ChapterGap)).toInt().coerceIn(3, 8)
}

@Composable
private fun DescriptionCard(text: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val style = ZeroTheme.typography.label.copy(lineHeight = 1.6.em)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = { expanded = !expanded },
    ) {
        Text(
            text = stringResource(R.string.detail_description),
            style = ZeroTheme.typography.label,
            fontWeight = FontWeight.SemiBold,
            color = ZeroTheme.colors.content,
        )
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val widthPx = with(density) { maxWidth.roundToPx() }
            val overflows = remember(text, widthPx, style) {
                measurer.measure(
                    text = text,
                    style = style,
                    maxLines = CollapsedDescriptionLines,
                    constraints = Constraints(maxWidth = widthPx),
                ).hasVisualOverflow
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = text,
                    style = style,
                    color = ZeroTheme.colors.contentMuted,
                    maxLines = if (expanded) Int.MAX_VALUE else CollapsedDescriptionLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (overflows || expanded) {
                    Text(
                        text = stringResource(if (expanded) R.string.detail_collapse else R.string.detail_expand),
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.accent,
                        modifier = Modifier.align(Alignment.End).padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChapterHeader(count: Int, descending: Boolean, onToggleOrder: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(end = PageMargin - 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionTitle(text = stringResource(R.string.detail_chapters, count), modifier = Modifier.weight(1f))
        Text(
            text = stringResource(if (descending) R.string.detail_order_desc else R.string.detail_order_asc),
            style = ZeroTheme.typography.caption,
            color = ZeroTheme.colors.accent,
            modifier = Modifier
                .clip(RoundedRectangle(12.dp))
                .clickable(onClick = onToggleOrder)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun ChapterRow(
    chapters: List<ComicChapter>,
    columns: Int,
    currentId: String?,
    onClick: (ComicChapter) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin).padding(bottom = ChapterGap),
        horizontalArrangement = Arrangement.spacedBy(ChapterGap),
    ) {
        chapters.forEach { chapter ->
            ChapterTile(
                chapter = chapter,
                current = chapter.id == currentId,
                onClick = { onClick(chapter) },
                modifier = Modifier.weight(1f),
            )
        }
        repeat(columns - chapters.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun ChapterTile(
    chapter: ComicChapter,
    current: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = remember { RoundedRectangle(14.dp) }
    Box(
        modifier = modifier
            .height(ChapterHeight)
            .clip(shape)
            .background(if (current) ZeroTheme.colors.accentContainer else ZeroTheme.colors.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.chapter_number, chapter.number),
            style = ZeroTheme.typography.label,
            color = if (current) ZeroTheme.colors.onAccentContainer else ZeroTheme.colors.content,
            fontWeight = if (current) FontWeight.SemiBold else null,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val CardShape = RoundedCornerShape(22.dp)
private val PillShape = RoundedCornerShape(12.dp)
private val TileShape = RoundedCornerShape(16.dp)

/** White card of the detail page. */
@Composable
private fun DetailCard(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(CardShape)
            .background(ZeroTheme.colors.card)
            .padding(16.dp),
        content = content,
    )
}

/** Small gray label; [emphasized] draws the text in the accent color. */
@Composable
private fun InfoPill(text: String, onClick: (() -> Unit)? = null, emphasized: Boolean = false) {
    Text(
        text = text,
        style = ZeroTheme.typography.caption,
        color = if (emphasized) ZeroTheme.colors.accent else ZeroTheme.colors.contentMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(PillShape)
            .background(ZeroTheme.colors.content.copy(alpha = 0.05f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** Cover, title, authors, numbers and tags in one card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHeader(
    detail: ComicDetail,
    onAuthor: (String) -> Unit,
    onTag: (String) -> Unit,
    onTagLongPress: (String) -> Unit,
    placeholderCover: String?,
) {
    DetailCard {
        HeaderRow(albumId = detail.id, coverUrl = detail.coverUrl, placeholderCover = placeholderCover, title = detail.title) {
                if (detail.authors.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        detail.authors.forEach { author -> InfoPill(author, onClick = { onAuthor(author) }, emphasized = true) }
                    }
                }
                val stats = buildList {
                    detail.pageCount?.let { add(stringResource(R.string.detail_pages, it)) }
                    detail.likes?.let { add(stringResource(R.string.detail_likes, it)) }
                    detail.views?.let { add(stringResource(R.string.detail_views, it)) }
                }
                if (stats.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        stats.forEach { InfoPill(it) }
                    }
                }
        }
        if (detail.tags.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp)
                    .height(0.5.dp)
                    .background(ZeroTheme.colors.outline.copy(alpha = 0.3f)),
            )
            TagFlow(tags = detail.tags, onClick = onTag, onLongClick = onTagLongPress)
        }
    }
}

/** Cover on the left, title and [extras] on the right; the cover is the landing place of the list cover. */
@Composable
private fun HeaderRow(
    albumId: String,
    coverUrl: String,
    placeholderCover: String?,
    title: String,
    extras: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {},
) {
    var viewing by rememberSaveable { mutableStateOf(false) }
    if (viewing) CoverViewer(albumId, coverUrl, onDismiss = { viewing = false })
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        ComicCover(
            url = coverUrl,
            modifier = Modifier
                .weight(0.42f)
                .heroTarget(albumId)
                .clickable(interactionSource = null, indication = null) { viewing = true },
            placeholderUrl = placeholderCover,
        )
        Column(modifier = Modifier.weight(0.58f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = title,
                style = ZeroTheme.typography.title,
                fontWeight = FontWeight.SemiBold,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            extras()
        }
    }
}

/** Header shown while the album loads, built from the cover and title of the opened card. */
@Composable
private fun LoadingHeader(albumId: String, flight: HeroFlight, padding: PaddingValues) {
    val top = padding.calculateTopPadding() + 8.dp
    val header: @Composable () -> Unit = {
        DetailCard { HeaderRow(albumId = albumId, coverUrl = flight.coverUrl, placeholderCover = null, title = flight.title) }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= ExpandedWidth) {
            val sideWidth = (maxWidth * SidePaneFraction).coerceAtMost(SidePaneMaxWidth)
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(sideWidth).padding(top = top)) {
                    header()
                    DetailBodySkeleton()
                }
                Column(Modifier.weight(1f).padding(top = top)) { DetailBodySkeleton() }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(top = top)) {
                header()
                DetailBodySkeleton()
            }
        }
    }
}

/** Read button and the favorite, like and download tiles. */
@Composable
private fun DetailActions(
    detail: ComicDetail,
    state: DetailUiState,
    progress: ReadingRecord?,
    resumeChapter: ComicChapter?,
    download: AlbumDownload?,
    onRead: () -> Unit,
    onRestart: () -> Unit,
    onFavorite: () -> Unit,
    onLike: () -> Unit,
    onDownload: () -> Unit,
) {
    val chapterIds = detail.chapters.map { it.id }
    val downloaded = download != null && chapterIds.isNotEmpty() &&
        chapterIds.all { download.chapter(it)?.status == DownloadStatus.Done }
    val resuming = progress != null && resumeChapter != null
    val readingLog by appContainer().readingTime.log.collectAsStateWithLifecycle()
    val readMillis = readingLog.albums[detail.id]?.millis ?: 0L
    DetailCard {
        val hint = when {
            progress != null && resumeChapter != null && detail.chapters.size > 1 ->
                stringResource(R.string.detail_continue_chapter, resumeChapter.number, progress.page + 1)
            progress != null && resumeChapter != null -> stringResource(R.string.detail_continue_page, progress.page + 1)
            detail.chapters.size > 1 -> stringResource(R.string.detail_start_chapter_hint)
            else -> stringResource(R.string.detail_start_page_hint)
        }
        ReadButton(
            title = stringResource(if (resuming) R.string.detail_continue else R.string.start_reading),
            hint = if (readMillis >= ReadingLog.MinuteMillis) {
                "$hint · " + stringResource(R.string.detail_reading_time, durationText(readMillis))
            } else {
                hint
            },
            onClick = onRead,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (resuming) {
                ActionTile(
                    icon = MiuixIcons.Symbol.Refresh.vector(),
                    text = stringResource(R.string.detail_read_from_start),
                    active = false,
                    enabled = true,
                    onClick = onRestart,
                    modifier = Modifier.weight(1f),
                )
            }
            ActionTile(
                icon = if (state.favorite) MiuixIcons.Symbol.FavoritesFill.vector() else MiuixIcons.Symbol.Favorites.vector(),
                text = stringResource(if (state.favorite) R.string.detail_favorited else R.string.detail_favorite),
                active = state.favorite,
                enabled = !state.favoriteBusy,
                onClick = onFavorite,
                modifier = Modifier.weight(1f),
            )
            ActionTile(
                icon = MiuixIcons.Symbol.LikeSelected.vector(),
                text = stringResource(if (state.liked) R.string.detail_liked_state else R.string.detail_like),
                active = state.liked,
                enabled = !state.likeBusy && !state.liked,
                onClick = onLike,
                modifier = Modifier.weight(1f),
            )
            ActionTile(
                icon = MiuixIcons.Symbol.Download.vector(),
                text = stringResource(
                    when {
                        downloaded -> R.string.detail_downloaded
                        download?.waiting == true -> R.string.detail_downloading
                        else -> R.string.detail_download
                    },
                ),
                active = downloaded,
                enabled = true,
                onClick = onDownload,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ReadButton(title: String, hint: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(ZeroTheme.colors.accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(imageVector = MiuixIcons.Symbol.Read.vector(), contentDescription = null, tint = ZeroTheme.colors.onAccent, modifier = Modifier.size(26.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = ZeroTheme.typography.body, fontWeight = FontWeight.SemiBold, color = ZeroTheme.colors.onAccent)
            Text(
                text = hint,
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.onAccent.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(imageVector = MiuixIcons.Symbol.ChevronForward.vector(), contentDescription = null, tint = ZeroTheme.colors.onAccent, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ActionTile(
    icon: ImageVector,
    text: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = if (active) ZeroTheme.colors.onAccentContainer else ZeroTheme.colors.content
    Column(
        modifier = modifier
            .clip(TileShape)
            .background(if (active) ZeroTheme.colors.accentContainer else ZeroTheme.colors.content.copy(alpha = 0.05f))
            .clickable(enabled = enabled || active, onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
        Text(text = text, style = ZeroTheme.typography.label, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Authors, works, characters and album number as list rows. */
@Composable
private fun DetailInfo(
    detail: ComicDetail,
    onValues: (String, List<String>) -> Unit,
    onCopyId: () -> Unit,
) {
    ListSection(title = stringResource(R.string.detail_info)) {
        listOf(
            R.string.detail_info_authors to detail.authors,
            R.string.detail_info_works to detail.works,
            R.string.detail_info_actors to detail.actors,
        ).forEach { (labelRes, values) ->
            if (values.isNotEmpty()) {
                val label = stringResource(labelRes)
                ArrowPreference(
                    title = label,
                    endActions = { InfoValue(values.joinToString("、")) },
                    onClick = { onValues(label, values) },
                )
            }
        }
        ListRow(
            title = stringResource(R.string.detail_info_id),
            endActions = {
                InfoValue(detail.id)
                Icon(
                    imageVector = MiuixIcons.Symbol.Copy.vector(),
                    contentDescription = stringResource(R.string.detail_copy_id),
                    tint = ZeroTheme.colors.accent,
                    modifier = Modifier.padding(start = 8.dp).size(20.dp),
                )
            },
            onClick = onCopyId,
        )
    }
}

@Composable
private fun InfoValue(text: String) {
    Text(
        text = text,
        style = ZeroTheme.typography.body,
        color = ZeroTheme.colors.contentMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.End,
        modifier = Modifier.widthIn(max = 180.dp),
    )
}
