package com.jmcomiccu.feature.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.layout.PaddingValues
import com.zeroui.kit.components.ListSection
import com.jmcomiccu.data.ReaderBackground
import android.content.res.Configuration
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import coil3.SingletonImageLoader
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.comic.ReaderPage
import com.jmcomiccu.comic.readerPageRequest
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.jmcomiccu.data.ReaderMode
import com.jmcomiccu.data.ImageQuality
import com.jmcomiccu.data.ReaderPrefs
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.chapterLabel
import com.jmcomiccu.feature.comic.errorText
import com.jmcomiccu.feature.settings.LocalAppController
import com.jmcomiccu.feature.settings.observe
import com.zeroui.kit.components.BackButton
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.CardSlice
import com.zeroui.kit.components.DropdownPreference
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.SlicePosition
import com.zeroui.kit.components.Slider
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.glass.FloatingPanel
import com.zeroui.kit.glass.LiquidSlider
import com.zeroui.kit.glass.LocalLiquidIntensity
import com.zeroui.kit.glass.PanelBackdrop
import com.zeroui.kit.glass.PanelMaterial
import com.zeroui.kit.glass.panelSource
import com.zeroui.kit.glass.rememberPanelBackdrop
import com.zeroui.kit.theme.ZeroTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.DisplayBrightness
import top.yukonga.miuix.kmp.icon.symbol.JumpNext
import top.yukonga.miuix.kmp.icon.symbol.JumpPrevious
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Tune
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.animateScrollBy
import com.jmcomiccu.data.together.ReadingSpot
import com.jmcomiccu.data.together.RoomBook
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.together.PeerTrack
import com.jmcomiccu.feature.together.TogetherOverlay
import com.jmcomiccu.feature.together.TogetherReaderEffects
import com.jmcomiccu.feature.together.TogetherSheet
import com.jmcomiccu.feature.together.rememberOpenRoomBook
import com.jmcomiccu.feature.together.unreadCount
import com.zeroui.kit.components.Badge
import kotlin.math.abs
import top.yukonga.miuix.kmp.icon.symbol.SharedMembers

private const val PlaceholderRatio = 0.7f
private const val MinBrightness = 0.02f
internal val PanelMargin = 12.dp
private val PageGap = 8.dp
private val PanelMaxWidth = 640.dp
private val WideStripWidth = 760.dp
private const val BackgroundFadeMillis = 450
private const val AutoActivityMillis = 30_000L
private const val NearPages = 2
internal const val TapScrollShare = 0.75f
internal const val TapScrollMillis = 220

/** Reader for one chapter in a vertical strip or one screen per page; a tap shows or hides the floating panels, and in the strip a tap near the top or bottom scrolls it. */
@Composable
fun ReaderScreen(albumId: String, chapterId: String, onBack: () -> Unit) {
    val viewModel = appViewModel(key = "reader:$albumId:$chapterId") { ReaderViewModel(comics, history, downloads, albumId, chapterId, taste, readingTime) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val controller = LocalAppController.current
    val prefs = controller.observe { it.reader }
    var chrome by rememberSaveable { mutableStateOf(true) }
    var showChapters by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    val together = appContainer().together
    var showTogether by rememberSaveable { mutableStateOf(false) }
    val openTogether = { showTogether = true }
    val room = together.room.collectAsStateWithLifecycle().value?.takeIf { it.book?.albumId == albumId }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val pageCount = state.pages.size
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val paged = prefs.paged
    val rightToLeft = prefs.mode == ReaderMode.RightToLeft
    val spreads = remember(pageCount, paged, landscape, prefs.spreadInLandscape) {
        buildSpreads(pageCount, spread = paged && landscape && prefs.spreadInLandscape)
    }
    val pagerState = rememberPagerState { spreads.size + 1 }
    val pagerZoomList = rememberLazyListState()
    val currentPage by remember(pageCount, paged, spreads) {
        derivedStateOf {
            if (paged) {
                spreads.getOrNull(pagerState.currentPage)?.first() ?: (pageCount - 1).coerceAtLeast(0)
            } else {
                val info = listState.layoutInfo
                val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
                val index = info.visibleItemsInfo
                    .firstOrNull { it.offset <= center && it.offset + it.size > center }
                    ?.index
                    ?: listState.firstVisibleItemIndex
                index.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            }
        }
    }
    var dragTarget by remember { mutableStateOf<Int?>(null) }
    val zoom = rememberReaderZoomState(if (paged) pagerZoomList else listState)
    val panel = rememberPanelBackdrop()
    val edgeColors = remember(state.chapterId) { mutableStateMapOf<Int, Color>() }
    val reportEdge: ((Int, Color) -> Unit)? = if (prefs.background == ReaderBackground.Auto) {
        { index, color -> edgeColors[index] = color }
    } else {
        null
    }
    val targetBackground = prefs.background.fixedColor() ?: edgeColors[currentPage] ?: Color.Black
    val background by animateColorAsState(targetBackground, tween(BackgroundFadeMillis), label = "readerBackground")
    val battery by rememberBatteryLevel()
    val clock by rememberClockText()

    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }
    if (auto) {
        LaunchedEffect(Unit) {
            while (isActive) {
                viewModel.onActivity()
                delay(AutoActivityMillis)
            }
        }
    }

    ImmersiveMode(hideBars = !chrome, keepScreenOn = prefs.keepScreenOn)
    WindowBrightness(prefs)
    LaunchedEffect(state.chapterId, pageCount, paged, spreads) {
        if (pageCount == 0) return@LaunchedEffect
        val start = viewModel.startPage(state.chapterId).coerceIn(0, pageCount - 1)
        if (paged) pagerState.scrollToPage(spreadIndexOf(spreads, start)) else listState.scrollToItem(start)
        snapshotFlow { currentPage }.collect { viewModel.onPageVisible(state.chapterId, it) }
    }
    LaunchedEffect(dragTarget, paged, spreads) {
        val target = dragTarget ?: return@LaunchedEffect
        if (paged) pagerState.scrollToPage(spreadIndexOf(spreads, target)) else listState.scrollToItem(target)
    }
    LaunchedEffect(state.chapterId) {
        zoom.reset()
        auto = false
    }
    if (paged) LaunchedEffect(pagerState.currentPage) { zoom.reset() }
    TogetherReaderEffects(
        together = together,
        room = room,
        albumId = albumId,
        chapterId = state.chapterId,
        chapters = state.chapters,
        pageCount = pageCount,
        strip = listState.takeUnless { paged },
        currentPage = { currentPage },
        spots = viewModel.spot,
        samePlace = { a, b -> if (paged) spreadIndexOf(spreads, a) == spreadIndexOf(spreads, b) else abs(a - b) <= 1 },
        openChapter = viewModel::openAt,
        scrollTo = { page ->
            val near = abs(page - currentPage) <= NearPages
            val index = if (paged) spreadIndexOf(spreads, page) else page
            when {
                paged && near -> pagerState.animateScrollToPage(index)
                paged -> pagerState.scrollToPage(index)
                near -> listState.animateScrollToItem(index)
                else -> listState.scrollToItem(index)
            }
        },
    )
    if (auto && pageCount > 0) {
        if (paged) {
            AutoTurnEffect(pagerState, prefs.autoTurnSeconds, onEnd = { auto = false })
        } else {
            AutoScrollEffect(listState, prefs.autoScrollSpeed) { auto = false }
        }
    }

    val openChapter: (ComicChapter) -> Unit = { viewModel.openChapter(it.id) }
    val turn: (Int) -> Unit = { delta ->
        scope.launch {
            val target = (pagerState.currentPage + delta).coerceIn(0, spreads.size)
            pagerState.animateScrollToPage(target)
        }
    }

    val jump: (Int) -> Unit = { direction ->
        scope.launch {
            val distance = zoom.size.height * TapScrollShare / zoom.transform.scale
            listState.animateScrollBy(direction * distance, tween(TapScrollMillis))
        }
    }

    CompositionLocalProvider(
        LocalReaderInk provides inkOn(targetBackground),
        LocalImageQuality provides prefs.imageQuality,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(background)
                .pointerInput(viewModel) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            viewModel.onActivity()
                        }
                    }
                },
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize().panelSource(panel).background(background).clipToBounds()) {
                val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
                val zoomed by remember(zoom) { derivedStateOf { zoom.zoomed } }
                when {
                    state.pages.isNotEmpty() && paged -> {
                        val slotPx = if (spreads.any { it.size > 1 }) widthPx / 2 else widthPx
                        PreloadEffect(state.pages, currentPage, prefs.preloadPages, slotPx)
                        HorizontalPager(
                            state = pagerState,
                            reverseLayout = rightToLeft,
                            userScrollEnabled = !zoomed,
                            key = { index -> spreads.getOrNull(index)?.let { "${state.chapterId}:${it.first()}" } ?: "end" },
                            modifier = Modifier
                                .fillMaxSize()
                                .readerGestures(zoom) { offset ->
                                    when (tapAction(offset.x, widthPx.toFloat(), rightToLeft)) {
                                        TapAction.Previous -> turn(-1)
                                        TapAction.Next -> turn(1)
                                        TapAction.Toggle -> chrome = !chrome
                                    }
                                }
                                .zoomed(zoom),
                        ) { index ->
                            val spread = spreads.getOrNull(index)
                            if (spread == null) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    ChapterEnd(next = state.next, onNext = openChapter, onBack = onBack)
                                }
                            } else {
                                PagedSpread(
                                    pages = spread.map { state.pages[it] },
                                    rightToLeft = rightToLeft,
                                    slotPx = slotPx,
                                    zoomed = zoomed && index == pagerState.currentPage,
                                    onEdge = reportEdge,
                                )
                            }
                        }
                    }
                    state.pages.isNotEmpty() -> {
                        val side = if (prefs.limitWideWidth && maxWidth > WideStripWidth) (maxWidth - WideStripWidth) / 2 else 0.dp
                        val stripPx = widthPx - with(LocalDensity.current) { side.roundToPx() } * 2
                        PreloadEffect(state.pages, currentPage, prefs.preloadPages, stripPx)
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .readerGestures(
                                    zoom,
                                    immediate = { !chrome && stripTapAction(it.y, zoom.size.height) != TapAction.Toggle },
                                ) { offset ->
                                    val action = if (chrome) TapAction.Toggle else stripTapAction(offset.y, zoom.size.height)
                                    when (action) {
                                        TapAction.Previous -> jump(-1)
                                        TapAction.Next -> jump(1)
                                        TapAction.Toggle -> chrome = !chrome
                                    }
                                }
                                .zoomed(zoom),
                            contentPadding = PaddingValues(horizontal = side),
                            verticalArrangement = Arrangement.spacedBy(if (prefs.pageGap) PageGap else 0.dp),
                        ) {
                            items(state.pages, key = { "${state.chapterId}:${it.index}" }) { page ->
                                ReaderPageItem(page, stripPx, zoomed, reportEdge)
                            }
                            item(key = "end") {
                                ChapterEnd(
                                    next = state.next,
                                    onNext = openChapter,
                                    onBack = onBack,
                                )
                            }
                        }
                    }
                    state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StateMessage(message = errorText(state.error), onRetry = viewModel::retry)
                    }
                }
            }

            AnimatedVisibility(
                visible = chrome,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 },
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                ReaderTopPanel(
                    panel = panel,
                    title = state.title,
                    chapter = state.chapter?.let { chapterLabel(it) },
                    hasChapters = state.chapters.size > 1,
                    onBack = onBack,
                    onChapters = { showChapters = true },
                    actions = {
                        val unread = room?.unreadCount(state.chapters, state.chapterId) ?: 0
                        if (unread > 0) Badge(unread.toString())
                        IconButton(onClick = openTogether) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.SharedMembers.vector(),
                                contentDescription = stringResource(R.string.together_title),
                                tint = if (room != null) ZeroTheme.colors.accent else ZeroTheme.colors.content,
                            )
                        }
                    },
                )
            }

            AnimatedVisibility(
                visible = chrome,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                ReaderBottomPanel(
                    panel = panel,
                    track = {
                        if (room != null) PeerTrack(room, state.chapterId, pageCount, together::jumpTo, Modifier.padding(horizontal = 40.dp))
                    },
                    page = dragTarget ?: currentPage,
                    pageCount = pageCount,
                    hasPrevious = state.previous != null,
                    hasNext = state.next != null,
                    hasChapters = state.chapters.size > 1,
                    auto = auto,
                    onSeek = { dragTarget = it },
                    onSeekFinished = { dragTarget = null },
                    onPrevious = { state.previous?.let(openChapter) },
                    onNext = { state.next?.let(openChapter) },
                    onChapters = { showChapters = true },
                    onAuto = {
                        auto = !auto
                        if (auto) chrome = false
                    },
                    onSettings = { showSettings = true },
                )
            }

            if (room != null) {
                AnimatedVisibility(
                    visible = !chrome && pageCount > 0,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(PanelMargin),
                ) {
                    TogetherOverlay(room, state.chapters, state.chapterId, onOpen = openTogether)
                }
            }

            AnimatedVisibility(
                visible = !chrome && pageCount > 0,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(PanelMargin),
            ) {
                val shown = spreads.getOrNull(pagerState.currentPage)?.takeIf { paged && it.size > 1 }
                val pages = (shown?.let { "${it.first() + 1}-${it.last() + 1}" } ?: "${currentPage + 1}") + " / $pageCount" +
                    if (auto) " · " + stringResource(R.string.reader_auto_on) else ""
                Text(
                    text = if (prefs.showStatus) statusLine(clock, battery, pages) else pages,
                    style = ZeroTheme.typography.caption,
                    color = Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }

    if (showChapters) {
        ManagedBottomSheet(
            onDismiss = { showChapters = false },
            title = stringResource(R.string.reader_chapters),
        ) {
            ChapterList(
                titles = state.chapters.map { chapterLabel(it) },
                selected = state.chapters.indexOfFirst { it.id == state.chapterId },
                onPick = { index -> close { openChapter(state.chapters[index]) } },
            )
        }
    }
    if (showTogether) {
        val openBook = rememberOpenRoomBook()
        val spot by viewModel.spot.collectAsStateWithLifecycle()
        TogetherSheet(
            onDismiss = { showTogether = false },
            book = RoomBook(albumId, state.title, state.chapterId),
            spot = spot?.takeIf { it.chapterId == state.chapterId } ?: ReadingSpot(state.chapterId, 0),
            chapters = state.chapters,
            onOpen = { book, at -> if (book.albumId == albumId) at?.let(together::jumpTo) else openBook(book, at) },
        )
    }
    if (showSettings) {
        ManagedBottomSheet(
            onDismiss = { showSettings = false },
            title = stringResource(R.string.reader_settings),
        ) {
            ReaderSettings(prefs = prefs, onChange = controller::setReaderPrefs)
        }
    }
}

/** Scrolls [list] down at [speed] until its end; a touch pauses the scrolling for a moment. */
@Composable
internal fun AutoScrollEffect(list: LazyListState, speed: Int, factor: Float = 1f, onEnd: () -> Unit) {
    val density = LocalDensity.current
    val pixelsPerSecond = with(density) { autoScrollDpPerSecond(speed).dp.toPx() } * factor
    val end by rememberUpdatedState(onEnd)
    LaunchedEffect(list, pixelsPerSecond) {
        while (isActive) {
            try {
                list.scroll {
                    var last = withFrameNanos { it }
                    while (true) {
                        val now = withFrameNanos { it }
                        val consumed = scrollBy(pixelsPerSecond * (now - last) / 1_000_000_000f)
                        last = now
                        if (consumed == 0f && !list.canScrollForward) break
                    }
                }
                end()
                return@LaunchedEffect
            } catch (error: CancellationException) {
                if (!isActive) throw error
                delay(AutoResumeDelayMillis)
            }
        }
    }
}

/** Turns [pager] to the next screen every [seconds] until the last one. */
@Composable
private fun AutoTurnEffect(pager: PagerState, seconds: Int, onEnd: () -> Unit) {
    val end by rememberUpdatedState(onEnd)
    LaunchedEffect(pager, seconds) {
        while (isActive) {
            delay(seconds.coerceAtLeast(1) * 1000L)
            if (pager.currentPage >= pager.pageCount - 1) break
            pager.animateScrollToPage(pager.currentPage + 1)
        }
        end()
    }
}

/** Loads the pages after [current] into the image cache. */
@Composable
private fun PreloadEffect(pages: List<ReaderPage>, current: Int, count: Int, widthPx: Int) {
    val context = LocalContext.current
    val quality = LocalImageQuality.current
    LaunchedEffect(pages, current, count, widthPx, quality) {
        if (widthPx <= 0) return@LaunchedEffect
        val loader = SingletonImageLoader.get(context)
        for (index in preloadRange(current, pages.size, count)) {
            loader.enqueue(readerPageRequest(context, pages[index], widthPx, retryKey = 0, quality = quality))
        }
    }
}

/** One screen of the paged modes: a page, or two pages meeting in the middle. */
@Composable
private fun PagedSpread(pages: List<ReaderPage>, rightToLeft: Boolean, slotPx: Int, zoomed: Boolean, onEdge: ((Int, Color) -> Unit)?) {
    val ordered = if (rightToLeft) pages.asReversed() else pages
    Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        ordered.forEachIndexed { position, page ->
            val alignment = when {
                ordered.size == 1 -> Alignment.Center
                position == 0 -> Alignment.CenterEnd
                else -> Alignment.CenterStart
            }
            PagedImage(page, slotPx, zoomed, alignment, Modifier.weight(1f).fillMaxHeight(), onEdge)
        }
    }
}

@Composable
private fun PagedImage(
    page: ReaderPage,
    slotPx: Int,
    zoomed: Boolean,
    alignment: Alignment,
    modifier: Modifier,
    onEdge: ((Int, Color) -> Unit)?,
) {
    val context = LocalContext.current
    var retryKey by remember(page.url) { mutableIntStateOf(0) }
    val width = decodeWidth(slotPx, zoomed)
    val quality = LocalImageQuality.current
    val request = remember(page, width, retryKey, quality) {
        readerPageRequest(context, page, width, retryKey, placeholderWidthPx = if (width != slotPx) slotPx else null, quality = quality)
    }
    val painter = rememberAsyncImagePainter(request)
    val painterState by painter.state.collectAsState()
    PageEdgeColorEffect(painterState, onEdge != null) { onEdge?.invoke(page.index, it) }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            alignment = alignment,
            modifier = Modifier.fillMaxSize(),
        )
        PageStatus(page, painterState) { retryKey++ }
    }
}

/** Loading and error overlay of a page; an error is retried by a tap. */
@Composable
private fun PageStatus(page: ReaderPage, state: AsyncImagePainter.State, onRetry: () -> Unit) {
    when (state) {
        is AsyncImagePainter.State.Error -> Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clickable(onClick = onRetry).padding(24.dp),
        ) {
            Text(text = "${page.index + 1}", color = LocalReaderInk.current.copy(alpha = 0.5f))
            Text(text = stringResource(R.string.reader_page_failed), color = LocalReaderInk.current.copy(alpha = 0.8f))
        }
        is AsyncImagePainter.State.Success -> Unit
        is AsyncImagePainter.State.Loading -> if (state.painter == null) LoadingPage(page)
        else -> LoadingPage(page)
    }
}

@Composable
private fun LoadingPage(page: ReaderPage) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LoadingIndicator()
        Text(
            text = "${page.index + 1}",
            color = LocalReaderInk.current.copy(alpha = 0.5f),
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

private const val AutoResumeDelayMillis = 1_500L

@Composable
internal fun ReaderTopPanel(
    panel: PanelBackdrop,
    title: String,
    chapter: String?,
    hasChapters: Boolean,
    onBack: () -> Unit,
    onChapters: () -> Unit,
    actions: @Composable () -> Unit = {},
) {
    FloatingPanel(
        backdrop = panel,
        modifier = Modifier
            .widthIn(max = PanelMaxWidth)
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = PanelMargin, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onClick = onBack)
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.SemiBold,
                    color = ZeroTheme.colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (chapter != null) {
                    Text(
                        text = chapter,
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.contentMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions()
            if (hasChapters) {
                IconButton(onClick = onChapters) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.ListView.vector(),
                        contentDescription = stringResource(R.string.reader_chapters),
                        tint = ZeroTheme.colors.content,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ReaderBottomPanel(
    panel: PanelBackdrop,
    page: Int,
    pageCount: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    hasChapters: Boolean,
    auto: Boolean,
    onSeek: (Int) -> Unit,
    onSeekFinished: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onChapters: () -> Unit,
    onAuto: () -> Unit,
    onSettings: () -> Unit,
    track: @Composable () -> Unit = {},
) {
    FloatingPanel(
        backdrop = panel,
        modifier = Modifier
            .widthIn(max = PanelMaxWidth)
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = PanelMargin, vertical = PanelMargin),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            track()
            Row(verticalAlignment = Alignment.CenterVertically) {
                PageNumber(if (pageCount > 0) page + 1 else 0)
                PageSlider(
                    panel = panel,
                    page = page,
                    pageCount = pageCount,
                    onSeek = onSeek,
                    onSeekFinished = onSeekFinished,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                PageNumber(pageCount)
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ReaderAction(MiuixIcons.Symbol.JumpNext.vector(), stringResource(R.string.reader_previous), hasPrevious, onPrevious)
                ReaderAction(MiuixIcons.Symbol.ListView.vector(), stringResource(R.string.reader_chapters), hasChapters, onChapters)
                ReaderAction(
                    if (auto) MiuixIcons.Symbol.Pause.vector() else MiuixIcons.Symbol.Play.vector(),
                    stringResource(if (auto) R.string.reader_auto_stop else R.string.reader_auto),
                    pageCount > 0,
                    onAuto,
                )
                ReaderAction(MiuixIcons.Symbol.Tune.vector(), stringResource(R.string.reader_settings), true, onSettings)
                ReaderAction(MiuixIcons.Symbol.JumpPrevious.vector(), stringResource(R.string.reader_next), hasNext, onNext)
            }
        }
    }
}

@Composable
private fun PageNumber(value: Int) {
    Text(
        text = value.toString(),
        style = ZeroTheme.typography.caption,
        color = ZeroTheme.colors.content,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(min = 28.dp),
    )
}

/** Page slider; Liquid Glass uses the liquid slider, other materials the slider of the active style. */
@Composable
private fun PageSlider(
    panel: PanelBackdrop,
    page: Int,
    pageCount: Int,
    onSeek: (Int) -> Unit,
    onSeekFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val last = (pageCount - 1).coerceAtLeast(1).toFloat()
    val range = 0f..last
    val enabled = pageCount > 1
    var dragValue by remember { mutableStateOf<Float?>(null) }
    val value = dragValue ?: page.toFloat()
    val change: (Float) -> Unit = {
        if (enabled) {
            dragValue = it
            onSeek(it.roundToInt())
        }
    }
    val finish: () -> Unit = {
        dragValue = null
        onSeekFinished()
    }
    if (panel.material == PanelMaterial.Liquid) {
        val current by rememberUpdatedState(value)
        key(pageCount) {
            LiquidSlider(
                value = { current },
                onValueChange = change,
                onValueChangeFinished = finish,
                valueRange = range,
                intensity = LocalLiquidIntensity.current,
                modifier = modifier,
            )
        }
    } else {
        Slider(
            value = value,
            onValueChange = change,
            onValueChangeFinished = finish,
            valueRange = range,
            enabled = enabled,
            modifier = modifier,
        )
    }
}

@Composable
private fun ReaderAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f)
            .widthIn(min = 56.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = ZeroTheme.colors.content, modifier = Modifier.size(24.dp))
        Text(
            text = label,
            style = ZeroTheme.typography.caption,
            color = ZeroTheme.colors.content,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
internal fun ChapterList(titles: List<String>, selected: Int, onPick: (Int) -> Unit) {
    val currentIndex = selected.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0))
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
    ) {
        itemsIndexed(titles) { index, title ->
            val current = index == selected
            CardSlice(
                position = SlicePosition.of(index, titles.size),
                modifier = Modifier.fillMaxWidth(),
                onClick = { onPick(index) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        color = if (current) ZeroTheme.colors.accent else ZeroTheme.colors.content,
                        fontWeight = if (current) FontWeight.SemiBold else null,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (current) {
                        Text(
                            text = stringResource(R.string.reader_current),
                            style = ZeroTheme.typography.caption,
                            color = ZeroTheme.colors.accent,
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun ReaderSettings(prefs: ReaderPrefs, onChange: (ReaderPrefs) -> Unit) {
    var speed by remember(prefs.autoScrollSpeed) { mutableStateOf(prefs.autoScrollSpeed.toFloat()) }
    var seconds by remember(prefs.autoTurnSeconds) { mutableStateOf(prefs.autoTurnSeconds.toFloat()) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp),
    ) {
        ListSection(title = stringResource(R.string.reader_group_reading)) {
            DropdownPreference(
                title = stringResource(R.string.reader_mode),
                items = listOf(
                    stringResource(R.string.reader_mode_vertical),
                    stringResource(R.string.reader_mode_ltr),
                    stringResource(R.string.reader_mode_rtl),
                ),
                selectedIndex = prefs.mode.ordinal,
                onSelectedIndexChange = { onChange(prefs.copy(mode = ReaderMode.entries[it])) },
            )
            if (prefs.paged) {
                SwitchPreference(
                    title = stringResource(R.string.reader_spread),
                    summary = stringResource(R.string.reader_spread_summary),
                    checked = prefs.spreadInLandscape,
                    onCheckedChange = { onChange(prefs.copy(spreadInLandscape = it)) },
                )
            }
            DropdownPreference(
                title = stringResource(R.string.reader_preload),
                items = PreloadChoices.map { if (it == 0) stringResource(R.string.reader_preload_off) else stringResource(R.string.reader_preload_pages, it) },
                selectedIndex = PreloadChoices.indexOf(prefs.preloadPages).coerceAtLeast(0),
                onSelectedIndexChange = { onChange(prefs.copy(preloadPages = PreloadChoices[it])) },
            )
            DropdownPreference(
                title = stringResource(R.string.reader_image_quality),
                summary = stringResource(R.string.reader_image_quality_summary),
                items = listOf(
                    stringResource(R.string.reader_image_quality_high),
                    stringResource(R.string.reader_image_quality_medium),
                    stringResource(R.string.reader_image_quality_low),
                ),
                selectedIndex = prefs.imageQuality.ordinal,
                onSelectedIndexChange = { onChange(prefs.copy(imageQuality = ImageQuality.entries[it])) },
            )
            if (prefs.paged) {
                SettingSlider(
                    label = stringResource(R.string.reader_auto_interval, seconds.roundToInt()),
                    value = seconds,
                    range = 2f..30f,
                    onValueChange = { seconds = it },
                    onFinished = { onChange(prefs.copy(autoTurnSeconds = seconds.roundToInt())) },
                )
            } else {
                SettingSlider(
                    label = stringResource(R.string.reader_auto_speed, speed.roundToInt()),
                    value = speed,
                    range = 1f..10f,
                    onValueChange = { speed = it },
                    onFinished = { onChange(prefs.copy(autoScrollSpeed = speed.roundToInt())) },
                )
            }
        }
        ListSection(title = stringResource(R.string.reader_group_display)) {
            DropdownPreference(
                title = stringResource(R.string.reader_background),
                summary = if (prefs.background == ReaderBackground.Auto) stringResource(R.string.reader_background_auto_summary) else null,
                items = listOf(
                    stringResource(R.string.reader_background_black),
                    stringResource(R.string.reader_background_gray),
                    stringResource(R.string.reader_background_white),
                    stringResource(R.string.reader_background_auto),
                ),
                selectedIndex = prefs.background.ordinal,
                onSelectedIndexChange = { onChange(prefs.copy(background = ReaderBackground.entries[it])) },
            )
            SwitchPreference(
                title = stringResource(R.string.reader_status),
                summary = stringResource(R.string.reader_status_summary),
                checked = prefs.showStatus,
                onCheckedChange = { onChange(prefs.copy(showStatus = it)) },
            )
            if (!prefs.paged) {
                SwitchPreference(
                    title = stringResource(R.string.reader_page_gap),
                    checked = prefs.pageGap,
                    onCheckedChange = { onChange(prefs.copy(pageGap = it)) },
                )
                SwitchPreference(
                    title = stringResource(R.string.reader_limit_width),
                    summary = stringResource(R.string.reader_limit_width_summary),
                    checked = prefs.limitWideWidth,
                    onCheckedChange = { onChange(prefs.copy(limitWideWidth = it)) },
                )
            }
        }
        ScreenSettings(prefs, onChange)
    }
}

/** Brightness and screen-on options. */
@Composable
internal fun ScreenSettings(prefs: ReaderPrefs, onChange: (ReaderPrefs) -> Unit) {
    var brightness by remember(prefs.brightness) { mutableStateOf(prefs.brightness) }
    ListSection(title = stringResource(R.string.reader_group_screen)) {
        SwitchPreference(
            title = stringResource(R.string.reader_brightness_system),
            checked = prefs.followSystemBrightness,
            onCheckedChange = { onChange(prefs.copy(followSystemBrightness = it)) },
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.DisplayBrightness.vector(),
                contentDescription = stringResource(R.string.reader_brightness),
                tint = ZeroTheme.colors.contentMuted,
                modifier = Modifier.size(22.dp),
            )
            Slider(
                value = brightness,
                onValueChange = {
                    brightness = it
                    if (!prefs.followSystemBrightness) onChange(prefs.copy(brightness = it))
                },
                onValueChangeFinished = { onChange(prefs.copy(brightness = brightness, followSystemBrightness = false)) },
                valueRange = MinBrightness..1f,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
        }
        SwitchPreference(
            title = stringResource(R.string.reader_keep_screen_on),
            checked = prefs.keepScreenOn,
            onCheckedChange = { onChange(prefs.copy(keepScreenOn = it)) },
        )
        }
}

@Composable
internal fun SettingSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onFinished: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(text = label, style = ZeroTheme.typography.label, color = ZeroTheme.colors.content)
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}

/** Decode quality of the reader pages. */
private val LocalImageQuality = staticCompositionLocalOf { ImageQuality.High }

/** Page counts offered for preloading. */
private val PreloadChoices = listOf(0, 2, 3, 5, 8)

/** One page of the vertical strip; scrambled images are restored by the decoder of [readerPageRequest]. */
@Composable
private fun ReaderPageItem(page: ReaderPage, widthPx: Int, zoomed: Boolean, onEdge: ((Int, Color) -> Unit)?) {
    val context = LocalContext.current
    var retryKey by remember(page.url) { mutableIntStateOf(0) }
    var knownRatio by remember(page.url) { mutableStateOf<Float?>(null) }
    val width = decodeWidth(widthPx, zoomed)
    val quality = LocalImageQuality.current
    val request = remember(page, width, retryKey, quality) {
        readerPageRequest(context, page, width, retryKey, placeholderWidthPx = if (width != widthPx) widthPx else null, quality = quality)
    }
    val painter = rememberAsyncImagePainter(request)
    val painterState by painter.state.collectAsState()
    PageEdgeColorEffect(painterState, onEdge != null) { onEdge?.invoke(page.index, it) }
    if (painterState is AsyncImagePainter.State.Success) {
        val size = painter.intrinsicSize
        if (size.width > 0f && size.height > 0f) knownRatio = size.width / size.height
    }
    val ratio = knownRatio ?: PlaceholderRatio

    Box(modifier = Modifier.fillMaxWidth().aspectRatio(ratio), contentAlignment = Alignment.Center) {
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.matchParentSize(),
        )
        PageStatus(page, painterState) { retryKey++ }
    }
}

@Composable
private fun ChapterEnd(next: ComicChapter?, onNext: (ComicChapter) -> Unit, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = stringResource(R.string.reader_chapter_end), color = LocalReaderInk.current.copy(alpha = 0.7f))
        if (next != null) {
            TextButton(
                text = stringResource(R.string.reader_next_named, chapterLabel(next)),
                onClick = { onNext(next) },
                variant = ButtonVariant.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        TextButton(text = stringResource(R.string.reader_exit), onClick = onBack, modifier = Modifier.fillMaxWidth())
    }
}

/** Applies the reader brightness to the window while composed. */
@Composable
internal fun WindowBrightness(prefs: ReaderPrefs) {
    val window = LocalActivity.current?.window ?: return
    val value = if (prefs.followSystemBrightness) {
        WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    } else {
        prefs.brightness.coerceIn(MinBrightness, 1f)
    }
    DisposableEffect(window, value) {
        window.attributes = window.attributes.apply { screenBrightness = value }
        onDispose {
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
}

/** Hides the system bars while [hideBars] is true; keeps the screen on while [keepScreenOn] is true. */
@Composable
internal fun ImmersiveMode(hideBars: Boolean, keepScreenOn: Boolean, lightBackground: Boolean = false) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }
    DisposableEffect(hideBars) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hideBars) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { }
    }
    DisposableEffect(keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    DisposableEffect(lightBackground) {
        val lightStatus = controller.isAppearanceLightStatusBars
        val lightNavigation = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = lightBackground
        controller.isAppearanceLightNavigationBars = lightBackground
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNavigation
        }
    }
}
