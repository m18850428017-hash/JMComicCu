package com.jmcomiccu.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.ExploreSource
import com.jmcomiccu.comic.NovelChapterItem
import com.jmcomiccu.comic.NovelText
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.data.NovelPosition
import com.jmcomiccu.data.NovelProgressRepository
import com.jmcomiccu.data.ReaderBackground
import com.jmcomiccu.data.ReaderPrefs
import com.jmcomiccu.feature.explore.Loadable
import com.jmcomiccu.feature.explore.LoadableContent
import com.jmcomiccu.feature.explore.MessageViewModel
import com.jmcomiccu.feature.settings.LocalAppController
import com.jmcomiccu.feature.settings.observe
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.DropdownPreference
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.glass.panelSource
import com.zeroui.kit.glass.rememberPanelBackdrop
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Reader state of one chapter. */
@Immutable
data class NovelReaderState(
    val chapters: List<NovelChapterItem> = emptyList(),
    val chapterId: String = "",
    val text: Loadable<NovelText> = Loadable.Loading,
) {
    val index: Int get() = chapters.indexOfFirst { it.id == chapterId }
}

/** Loads chapter texts, moves between chapters and keeps the reading position. */
class NovelReaderViewModel(
    private val explore: ExploreSource,
    private val progress: NovelProgressRepository,
    private val novelId: String,
    chapterId: String,
) : MessageViewModel() {
    private val mutable = MutableStateFlow(NovelReaderState(chapterId = chapterId))

    val state: StateFlow<NovelReaderState> = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            (explore.novel(novelId) as? Outcome.Ok)?.let { info -> mutable.value = mutable.value.copy(chapters = info.value.chapters) }
        }
        load()
    }

    fun open(chapterId: String) {
        if (chapterId == mutable.value.chapterId) return
        mutable.value = mutable.value.copy(chapterId = chapterId)
        load()
    }

    fun step(delta: Int) {
        val current = mutable.value
        current.chapters.getOrNull(current.index + delta)?.let { open(it.id) }
    }

    fun load() {
        val id = mutable.value.chapterId
        mutable.value = mutable.value.copy(text = Loadable.Loading)
        viewModelScope.launch {
            val text = when (val outcome = explore.novelChapter(id)) {
                is Outcome.Ok -> Loadable.Ready(outcome.value)
                is Outcome.Err -> Loadable.Failed(outcome.message)
            }
            if (mutable.value.chapterId == id) mutable.value = mutable.value.copy(text = text)
        }
    }

    /** Paragraph to open [chapterId] at. */
    fun startParagraph(chapterId: String): Int =
        progress.position(novelId)?.takeIf { it.chapterId == chapterId }?.paragraph ?: 0

    fun onParagraphVisible(chapterId: String, paragraph: Int) =
        progress.record(NovelPosition(novelId, chapterId, paragraph))
}

/** Full screen text reader of a novel chapter; a tap near the top or bottom scrolls, a tap elsewhere shows or hides the panels. */
@Composable
fun NovelReaderScreen(novelId: String, chapterId: String, onBack: () -> Unit) {
    val progress = appContainer().novelProgress
    val viewModel = appViewModel(key = "novel-reader:$novelId") { NovelReaderViewModel(explore, progress, novelId, chapterId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val controller = LocalAppController.current
    val prefs = controller.observe { it.reader }
    var chrome by rememberSaveable { mutableStateOf(true) }
    var showChapters by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    var dragTarget by remember { mutableStateOf<Int?>(null) }
    var height by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val panel = rememberPanelBackdrop()
    val battery by rememberBatteryLevel()
    val clock by rememberClockText()

    val fixed = prefs.novelBackground.fixedColor()
    val background = fixed ?: ZeroTheme.colors.page
    val ink = if (fixed != null) inkOn(fixed) else ZeroTheme.colors.content
    val lightBackground = inkOn(background) != Color.White
    val text = (state.text as? Loadable.Ready)?.value
    val paragraphCount = text?.paragraphs?.size ?: 0
    val current by remember(paragraphCount) {
        derivedStateOf { listState.firstVisibleItemIndex.coerceIn(0, (paragraphCount - 1).coerceAtLeast(0)) }
    }
    val title = text?.title?.takeIf { it.isNotBlank() }
        ?: state.chapters.getOrNull(state.index)?.title
        ?: stringResource(R.string.novels_title)

    ImmersiveMode(hideBars = !chrome, keepScreenOn = prefs.keepScreenOn, lightBackground = lightBackground)
    WindowBrightness(prefs)
    LaunchedEffect(state.chapterId) { auto = false }
    LaunchedEffect(state.chapterId, paragraphCount) {
        if (paragraphCount == 0) return@LaunchedEffect
        listState.scrollToItem(viewModel.startParagraph(state.chapterId).coerceIn(0, paragraphCount - 1))
        snapshotFlow { current }.collect { viewModel.onParagraphVisible(state.chapterId, it) }
    }
    LaunchedEffect(dragTarget) { dragTarget?.let { listState.scrollToItem(it) } }
    if (auto && paragraphCount > 0) {
        AutoScrollEffect(listState, prefs.autoScrollSpeed, factor = TextScrollFactor) { auto = false }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background),
    ) {
        Box(modifier = Modifier.fillMaxSize().panelSource(panel).background(background)) {
            LoadableContent(state.text, PaddingValues(), onRetry = viewModel::load) { loaded ->
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                height = size.height
                                val action = if (chrome) TapAction.Toggle else stripTapAction(offset.y, size.height.toFloat())
                                val direction = when (action) {
                                    TapAction.Previous -> -1
                                    TapAction.Next -> 1
                                    TapAction.Toggle -> 0
                                }
                                if (direction == 0) {
                                    chrome = !chrome
                                } else {
                                    scope.launch {
                                        listState.animateScrollBy(direction * height * TapScrollShare, tween(TapScrollMillis))
                                    }
                                }
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    contentPadding = PaddingValues(
                        top = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding() + 16.dp,
                        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 56.dp,
                    ),
                ) {
                    items(loaded.paragraphs.size, key = { "${state.chapterId}:$it" }) { index ->
                        Text(
                            text = loaded.paragraphs[index],
                            style = ZeroTheme.typography.body.copy(
                                fontSize = prefs.novelFontSize.sp,
                                lineHeight = (prefs.novelFontSize * prefs.novelLineSpacing).sp,
                            ),
                            color = ink,
                            modifier = Modifier.widthIn(max = TextMaxWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                    item(key = "nav") {
                        Row(
                            modifier = Modifier.widthIn(max = TextMaxWidth).fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TextButton(
                                text = stringResource(R.string.novel_previous),
                                onClick = { viewModel.step(-1) },
                                enabled = state.index > 0,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = stringResource(R.string.novel_next),
                                onClick = { viewModel.step(1) },
                                enabled = state.index >= 0 && state.index < state.chapters.lastIndex,
                                variant = ButtonVariant.Primary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = chrome || text == null,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopPanel(
                panel = panel,
                title = title,
                chapter = state.chapters.getOrNull(state.index)?.title?.takeIf { it != title },
                hasChapters = state.chapters.size > 1,
                onBack = onBack,
                onChapters = { showChapters = true },
            )
        }

        AnimatedVisibility(
            visible = chrome && text != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReaderBottomPanel(
                panel = panel,
                page = dragTarget ?: current,
                pageCount = paragraphCount,
                hasPrevious = state.index > 0,
                hasNext = state.index >= 0 && state.index < state.chapters.lastIndex,
                hasChapters = state.chapters.size > 1,
                auto = auto,
                onSeek = { dragTarget = it },
                onSeekFinished = { dragTarget = null },
                onPrevious = { viewModel.step(-1) },
                onNext = { viewModel.step(1) },
                onChapters = { showChapters = true },
                onAuto = {
                    auto = !auto
                    if (auto) chrome = false
                },
                onSettings = { showSettings = true },
            )
        }

        AnimatedVisibility(
            visible = !chrome && paragraphCount > 0 && prefs.showStatus,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(PanelMargin),
        ) {
            val percent = if (paragraphCount > 1) current * 100 / (paragraphCount - 1) else 100
            Text(
                text = statusLine(clock, battery, "$percent%"),
                style = ZeroTheme.typography.caption,
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }

    if (showChapters) {
        ManagedBottomSheet(onDismiss = { showChapters = false }, title = stringResource(R.string.reader_chapters)) {
            ChapterList(
                titles = state.chapters.map { it.title },
                selected = state.index,
                onPick = { index -> close { viewModel.open(state.chapters[index].id) } },
            )
        }
    }
    if (showSettings) {
        ManagedBottomSheet(onDismiss = { showSettings = false }, title = stringResource(R.string.reader_settings)) {
            NovelSettings(prefs = prefs, onChange = controller::setReaderPrefs)
        }
    }
}

@Composable
private fun NovelSettings(prefs: ReaderPrefs, onChange: (ReaderPrefs) -> Unit) {
    var size by remember(prefs.novelFontSize) { mutableStateOf(prefs.novelFontSize.toFloat()) }
    var spacing by remember(prefs.novelLineSpacing) { mutableStateOf(prefs.novelLineSpacing) }
    var speed by remember(prefs.autoScrollSpeed) { mutableStateOf(prefs.autoScrollSpeed.toFloat()) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp),
    ) {
        ListSection(title = stringResource(R.string.reader_group_reading)) {
            SettingSlider(
                label = stringResource(R.string.reader_font_size, size.roundToInt()),
                value = size,
                range = 13f..28f,
                onValueChange = { size = it },
                onFinished = { onChange(prefs.copy(novelFontSize = size.roundToInt())) },
            )
            SettingSlider(
                label = stringResource(R.string.reader_line_spacing, (spacing * 10).roundToInt() / 10f),
                value = spacing,
                range = 1.3f..2.3f,
                onValueChange = { spacing = it },
                onFinished = { onChange(prefs.copy(novelLineSpacing = spacing)) },
            )
            SettingSlider(
                label = stringResource(R.string.reader_auto_speed, speed.roundToInt()),
                value = speed,
                range = 1f..10f,
                onValueChange = { speed = it },
                onFinished = { onChange(prefs.copy(autoScrollSpeed = speed.roundToInt())) },
            )
        }
        ListSection(title = stringResource(R.string.reader_group_display)) {
            DropdownPreference(
                title = stringResource(R.string.reader_background),
                items = listOf(
                    stringResource(R.string.reader_background_theme),
                    stringResource(R.string.reader_background_black),
                    stringResource(R.string.reader_background_gray),
                    stringResource(R.string.reader_background_white),
                ),
                selectedIndex = NovelBackgrounds.indexOf(prefs.novelBackground).coerceAtLeast(0),
                onSelectedIndexChange = { onChange(prefs.copy(novelBackground = NovelBackgrounds[it])) },
            )
            SwitchPreference(
                title = stringResource(R.string.reader_status),
                summary = stringResource(R.string.reader_status_summary),
                checked = prefs.showStatus,
                onCheckedChange = { onChange(prefs.copy(showStatus = it)) },
            )
        }
        ScreenSettings(prefs, onChange)
    }
}

private val NovelBackgrounds =
    listOf(ReaderBackground.Auto, ReaderBackground.Black, ReaderBackground.Gray, ReaderBackground.White)
private val TextMaxWidth = 720.dp
private const val TextScrollFactor = 0.35f
