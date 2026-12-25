package com.jmcomiccu.feature.together

import com.zeroui.kit.components.SectionTitle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.data.ReadingRecord
import com.jmcomiccu.data.together.EnterResult
import com.jmcomiccu.data.together.MaxNameLength
import com.jmcomiccu.data.together.ReadingSpot
import com.jmcomiccu.data.together.RoomBook
import com.jmcomiccu.data.together.RoomEnd
import com.jmcomiccu.data.together.RoomLink
import com.jmcomiccu.data.together.TogetherRepository
import com.jmcomiccu.data.together.TogetherRoom
import com.jmcomiccu.feature.account.appAccount
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.explore.RemoteImage
import com.jmcomiccu.feature.explore.TextEdge
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.components.readablePadding
import com.zeroui.kit.theme.ZeroTheme
import kotlin.random.Random
import kotlinx.coroutines.launch

private const val CodeInputLength = 400
private const val MaxRecent = 8
private val PageEdge = 12.dp
private val CardPadding = PaddingValues(16.dp)
private val CoverShape = RoundedCornerShape(8.dp)
private const val SheetShare = 0.72f

/** Tab last shown for a room, as its invite code and the tab index. */
private var lastTab: Pair<String, Int>? = null

/**
 * Page for reading together, opened from the Mine tab.
 *
 * @param onOpen leaves the page and shows the album of the room at a page.
 */
@Composable
internal fun TogetherScreen(onBack: () -> Unit, onOpen: (RoomBook, ReadingSpot?) -> Unit) {
    ZeroPageFrame(title = stringResource(R.string.together_title), onBack = onBack) { padding ->
        TogetherBody(book = null, spot = null, invite = null, padding = padding, sheetHeight = null, onOpen = onOpen)
    }
}

/**
 * Sheet for reading together, opened from the reader, the album page or an invite on the clipboard.
 *
 * @param book album offered for a new room; null when only joining is possible.
 * @param spot page a new room starts from.
 * @param chapters chapters of [book], when they are already known.
 * @param cover cover of [book], when it is already known.
 * @param invite invite code found on the clipboard; the sheet then only offers to join its room.
 * @param onOpen shows the album of the room at a page after the sheet has closed.
 */
@Composable
internal fun TogetherSheet(
    onDismiss: () -> Unit,
    book: RoomBook? = null,
    spot: ReadingSpot? = null,
    chapters: List<ComicChapter> = emptyList(),
    cover: String? = null,
    invite: String? = null,
    onOpen: (RoomBook, ReadingSpot?) -> Unit,
) {
    val window = LocalWindowInfo.current.containerSize.height
    val height = with(LocalDensity.current) { window.toDp() } * SheetShare
    ManagedBottomSheet(onDismiss = onDismiss, title = stringResource(R.string.together_title), fullWidth = true) {
        TogetherBody(
            book = book,
            spot = spot,
            invite = invite,
            padding = PaddingValues(),
            sheetHeight = height,
            knownChapters = chapters,
            knownCover = cover,
            onOpen = { target, at ->
                close {
                    onDismiss()
                    onOpen(target, at)
                }
            },
        )
    }
}

/** Start or room content; [sheetHeight] is the height inside a sheet and null on the page. */
@Composable
private fun TogetherBody(
    book: RoomBook?,
    spot: ReadingSpot?,
    invite: String?,
    padding: PaddingValues,
    sheetHeight: Dp?,
    onOpen: (RoomBook, ReadingSpot?) -> Unit,
    knownChapters: List<ComicChapter> = emptyList(),
    knownCover: String? = null,
) {
    val container = appContainer()
    val together = container.together
    val room by together.room.collectAsStateWithLifecycle()
    var entering by remember { mutableStateOf(false) }
    val albumId = room?.book?.albumId ?: book?.albumId
    val chapters by produceState(knownChapters.takeIf { albumId == book?.albumId }.orEmpty(), albumId) {
        if (albumId != null && (value.isEmpty() || albumId != book?.albumId)) {
            value = (container.comics.detail(albumId) as? Outcome.Ok)?.value?.chapters.orEmpty()
        }
    }
    val current = room
    if (current == null || entering) {
        StartContent(
            padding = padding,
            modifier = sheetHeight?.let { Modifier.heightIn(max = it) } ?: Modifier.fillMaxSize(),
            insets = sheetHeight == null,
            together = together,
            book = book,
            spot = spot,
            chapters = chapters,
            cover = knownCover,
            invite = invite,
            onEntering = { entering = it },
            onJoined = onOpen,
        )
    } else {
        RoomContent(
            padding = padding,
            modifier = sheetHeight?.let { Modifier.height(it) } ?: Modifier.fillMaxSize(),
            insets = sheetHeight == null,
            together = together,
            room = current,
            chapters = chapters,
            onOpen = { at -> current.book?.let { onOpen(it, at) } },
        )
    }
}

/** Album chosen for a new room; [chapterId] is null until its chapters are looked up. */
private data class Pick(val albumId: String, val title: String, val cover: String?, val chapterId: String?, val page: Int)

@Composable
private fun StartContent(
    padding: PaddingValues,
    modifier: Modifier,
    insets: Boolean,
    together: TogetherRepository,
    book: RoomBook?,
    spot: ReadingSpot?,
    chapters: List<ComicChapter>,
    cover: String?,
    invite: String?,
    onEntering: (Boolean) -> Unit,
    onJoined: (RoomBook, ReadingSpot?) -> Unit,
) {
    val container = appContainer()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val account = appAccount()
    val saved by together.saved.collectAsStateWithLifecycle()
    val history by container.history.records.collectAsStateWithLifecycle()
    val suggested = stringResource(R.string.together_name_default, remember { Random.nextInt(100, 1000) })
    val lastName = remember(together) { together.name.value }
    val name = rememberTextFieldState(lastName.ifEmpty { suggested })
    val code = rememberTextFieldState(invite.orEmpty())
    var pick by remember {
        mutableStateOf(
            book?.let { Pick(it.albumId, it.title, cover ?: container.history.progress(it.albumId)?.coverUrl, it.chapterId, spot?.page ?: 0) },
        )
    }
    LaunchedEffect(pick?.albumId) {
        val chosen = pick?.takeIf { it.cover.isNullOrBlank() } ?: return@LaunchedEffect
        val detail = (container.comics.detail(chosen.albumId) as? Outcome.Ok)?.value ?: return@LaunchedEffect
        pick = chosen.copy(cover = detail.coverUrl)
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val enter: (Boolean, suspend () -> EnterResult) -> Unit = { open, action ->
        if (!busy) {
            keyboard?.hide()
            together.setName(account?.username ?: name.text.toString().ifBlank { suggested })
            busy = true
            error = null
            onEntering(true)
            scope.launch {
                try {
                    when (val result = action()) {
                        is EnterResult.Entered -> if (open) onJoined(result.book, result.spot)
                        is EnterResult.Failed -> error = roomEndText(result.reason)
                        EnterResult.BadCode -> error = R.string.together_bad_code
                    }
                } finally {
                    busy = false
                    onEntering(false)
                }
            }
        }
    }
    val create: (Pick) -> Unit = { chosen ->
        enter(false) {
            val chapterId = chosen.chapterId
                ?: (container.comics.detail(chosen.albumId) as? Outcome.Ok)?.value?.chapters?.firstOrNull()?.id
            if (chapterId == null) {
                EnterResult.Failed(RoomEnd.Unreachable)
            } else {
                together.create(RoomBook(chosen.albumId, chosen.title, chapterId), ReadingSpot(chapterId, chosen.page))
            }
        }
    }
    val join: () -> Unit = { if (code.text.isNotBlank()) enter(true) { together.join(code.text.toString()) } }
    BoxWithConstraints(modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(readablePadding(padding, maxWidth))
                .then(if (insets) Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)) else Modifier)
                .padding(start = PageEdge, end = PageEdge, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (invite != null) NoteBox(stringResource(R.string.together_clip_found))
            val joinSection: @Composable () -> Unit = {
                Heading(stringResource(R.string.together_join_title))
                Card(contentPadding = CardPadding) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextField(
                            state = code,
                            label = stringResource(R.string.together_code_hint),
                            useLabelAsPlaceholder = true,
                            enabled = !busy,
                            inputTransformation = InputTransformation.maxLengthTrim(CodeInputLength),
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
                            onKeyboardAction = { join() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            text = stringResource(R.string.together_join),
                            onClick = join,
                            enabled = !busy && code.text.isNotBlank(),
                            variant = if (invite != null) ButtonVariant.Primary else ButtonVariant.Secondary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            joinSection()
            when {
                error != null -> NoteBox(stringResource(error!!), danger = true)
                busy -> NoteBox(stringResource(R.string.together_connecting))
            }
            if (account == null) Card(contentPadding = CardPadding) {
                TextField(
                    state = name,
                    label = stringResource(R.string.together_name),
                    enabled = !busy,
                    inputTransformation = InputTransformation.maxLengthTrim(MaxNameLength),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (invite == null && (book != null || history.isNotEmpty())) {
                if (book != null) Heading(stringResource(R.string.together_create))
                val chosen = pick
                if (chosen != null) {
                    Card(contentPadding = CardPadding) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Cover(chosen.cover, 52.dp)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = chosen.title,
                                        style = ZeroTheme.typography.body,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val start = chosen.chapterId?.let { ReadingSpot(it, chosen.page) }
                                    NotePill(
                                        if (start != null) {
                                            stringResource(R.string.together_start_at, spotLabel(start, chapters.takeIf { chosen.albumId == book?.albumId }.orEmpty()))
                                        } else {
                                            stringResource(R.string.together_start_first)
                                        },
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (history.isNotEmpty()) {
                                    TextButton(
                                        text = stringResource(R.string.together_change),
                                        onClick = { pick = null },
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                TextButton(
                                    text = stringResource(R.string.together_create),
                                    onClick = { create(chosen) },
                                    enabled = !busy,
                                    variant = ButtonVariant.Primary,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                } else {
                    AlbumPicker(recent = history, onPick = { pick = it })
                }
            }
            saved?.takeIf { invite == null }?.let { last ->
                ListCard {
                    ListRow(
                        title = stringResource(R.string.together_resume),
                        summary = last.title,
                        enabled = !busy,
                        onClick = { enter(true) { together.resume() } },
                    )
                }
            }
            if (invite == null) NoteBox(stringResource(R.string.together_summary) + "\n" + stringResource(R.string.together_privacy))
        }
    }
}

/** Albums read last, to choose another one for the room. */
@Composable
private fun AlbumPicker(recent: List<ReadingRecord>, onPick: (Pick) -> Unit) {
    Heading(stringResource(R.string.together_recent))
    ListCard {
        recent.take(MaxRecent).forEach { record ->
            PickRow(record.title, record.coverUrl, stringResource(R.string.together_page, record.page + 1)) {
                onPick(Pick(record.albumId, record.title, record.coverUrl, record.chapterId, record.page))
            }
        }
    }
}

@Composable
private fun PickRow(title: String, cover: String?, detail: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(cover, 44.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = title, style = ZeroTheme.typography.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) {
                Text(text = detail, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Cover(url: String?, width: Dp) {
    RemoteImage(url = url?.takeIf { it.isNotBlank() }, modifier = Modifier.width(width).aspectRatio(3f / 4f).clip(CoverShape))
}

/** Small title of a group of cards. */
@Composable
private fun Heading(text: String) {
    SectionTitle(text, insideMargin = PaddingValues(horizontal = TextEdge - PageEdge, vertical = 4.dp))
}

@Composable
private fun RoomContent(
    padding: PaddingValues,
    modifier: Modifier,
    insets: Boolean,
    together: TogetherRepository,
    room: TogetherRoom,
    chapters: List<ComicChapter>,
    onOpen: (ReadingSpot?) -> Unit,
) {
    var tab by rememberSaveable {
        mutableIntStateOf(lastTab?.takeIf { it.first == room.code }?.second ?: if (room.others.isEmpty()) 1 else 0)
    }
    LaunchedEffect(room.code, tab) { lastTab = room.code to tab }
    BoxWithConstraints(modifier) {
        val readable = readablePadding(padding, maxWidth)
        val direction = LocalLayoutDirection.current
        Column(
            modifier = Modifier.fillMaxSize().padding(top = readable.calculateTopPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val sides = Modifier.padding(
                start = readable.calculateStartPadding(direction),
                end = readable.calculateEndPadding(direction),
            )
            TabRow(
                tabs = listOf(stringResource(R.string.together_tab_comments), stringResource(R.string.together_tab_room)),
                selectedTabIndex = tab,
                onTabSelected = { tab = it },
                modifier = sides.fillMaxWidth().padding(horizontal = PageEdge, vertical = 4.dp),
            )
            if (room.link != RoomLink.Online) {
                NotePill(stringResource(R.string.together_reconnecting), Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(8.dp))
            if (tab == 0) {
                TogetherComments(together, room, chapters, onOpen, sides.weight(1f), insets)
            } else {
                TogetherMembers(together, room, chapters, onOpen, sides.weight(1f), insets)
            }
        }
    }
}
