package com.jmcomiccu.feature.explore

import com.jmcomiccu.feature.comic.ListLoading
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.AccountTask
import com.jmcomiccu.comic.CheckInEvent
import com.jmcomiccu.comic.DailyCheckIn
import com.jmcomiccu.comic.MemberSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.TagBlockState
import com.jmcomiccu.comic.TaskKind
import com.jmcomiccu.comic.TaskList
import com.jmcomiccu.comic.TrackedComic
import com.jmcomiccu.comic.UserAccount
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.feature.account.SignInFeature
import com.jmcomiccu.feature.account.SignInPage
import com.jmcomiccu.feature.account.appAccount
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.comic.CenterLoading
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.errorText
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.Badge
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Page that asks to sign in when no account is signed in. */
@Composable
internal fun MemberPage(
    title: String,
    onBack: () -> Unit,
    snackbar: SnackbarHostState? = null,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    feature: SignInFeature = SignInFeature.General,
    content: @Composable (PaddingValues, UserAccount) -> Unit,
) {
    val account = appAccount()
    ZeroPageFrame(
        title = title,
        onBack = onBack,
        snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) },
        actions = { if (account != null) actions() },
    ) { padding ->
        if (account == null) {
            SignInPage(padding, feature)
        } else {
            content(padding, account)
        }
    }
}

/** Date of epoch [seconds] in the device zone. */
private fun epochDate(seconds: Long): String = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).toLocalDate().toString()

/** Albums followed for serial updates; long press unfollows. */
@Composable
fun TrackingScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    MemberPage(stringResource(R.string.tracking_title), onBack, snackbar, feature = SignInFeature.Tracking) { padding, account ->
        val viewModel = appViewModel(key = "tracking:${account.id}") {
            PagedListViewModel<TrackedComic>({ it.card.id }) { page -> member.trackedComics(page) }
        }
        val list by viewModel.list.collectAsStateWithLifecycle()
        val listState = rememberLazyListState()
        var removing by remember { mutableStateOf<TrackedComic?>(null) }
        MessageEffect(viewModel.messages, snackbar)
        ListLoadMoreEffect(listState, viewModel::loadMore)
        val member = appContainer().member
        LazyColumn(state = listState, contentPadding = listPadding(padding)) {
            if (list.items.isNotEmpty()) {
                item(key = "hint") {
                    Text(
                        text = stringResource(R.string.tracking_hint),
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.contentMuted,
                        modifier = Modifier.padding(horizontal = TextEdge, vertical = 4.dp),
                    )
                }
            }
            pagedItems(
                list,
                key = { it.card.id },
                onRetry = viewModel::retry,
                empty = {
                    StateMessage(
                        message = stringResource(R.string.tracking_empty),
                        hint = stringResource(R.string.tracking_empty_hint),
                        actionText = stringResource(R.string.tracking_browse),
                        onAction = { onNavigate(AppRoute.Latest) },
                    )
                },
            ) { item ->
                MediaRow(
                    title = item.card.title,
                    imageUrl = item.card.coverUrl,
                    subtitle = item.card.author,
                    caption = item.updatedAtSeconds?.let { stringResource(R.string.tracking_updated, epochDate(it)) },
                    onClick = { onNavigate(AppRoute.AlbumDetail(item.card.id)) },
                    onLongClick = { removing = item },
                )
            }
        }
        removing?.let { item ->
            ConfirmDialog(
                title = stringResource(R.string.tracking_remove),
                message = item.card.title,
                onDismiss = { removing = null },
                onConfirm = {
                    removing = null
                    viewModel.act({ member.toggleTracking(item.card.id) }) { viewModel.remove { it.card.id == item.card.id } }
                },
            )
        }
    }
}

/** Account tag block setting with the selection being edited. */
class TagBlockViewModel(private val member: MemberSource) : MessageViewModel() {
    private val mutableState = MutableStateFlow<Loadable<TagBlockState>>(Loadable.Loading)
    private val mutableSelected = MutableStateFlow<Set<String>>(emptySet())
    private val mutableSaving = MutableStateFlow(false)

    val state: StateFlow<Loadable<TagBlockState>> = mutableState.asStateFlow()
    val selected: StateFlow<Set<String>> = mutableSelected.asStateFlow()
    val saving: StateFlow<Boolean> = mutableSaving.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        mutableState.value = Loadable.Loading
        viewModelScope.launch {
            mutableState.value = when (val outcome = member.tagBlock()) {
                is Outcome.Ok -> {
                    mutableSelected.value = outcome.value.tags.filter { it.blocked }.map { it.tag }.toSet()
                    Loadable.Ready(outcome.value)
                }
                is Outcome.Err -> Loadable.Failed(outcome.message)
            }
        }
    }

    fun toggle(tag: String) {
        mutableSelected.value = mutableSelected.value.let { if (tag in it) it - tag else it + tag }
    }

    fun save() {
        if (mutableSaving.value) return
        mutableSaving.value = true
        viewModelScope.launch {
            val outcome = member.saveTagBlock(mutableSelected.value.toList())
            report(outcome)
            if (outcome is Outcome.Ok) reload()
            mutableSaving.value = false
        }
    }
}

/** Tags blocked on this device, followed by the tag block setting of the account. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagBlockScreen(onBack: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val blocked = appContainer().blockedWords
    val words by blocked.words.collectAsStateWithLifecycle()
    val account = appAccount()
    val input = rememberTextFieldState()
    val add = { if (blocked.add(input.text.toString())) input.clearText() }
    ZeroPageFrame(
        title = stringResource(R.string.tag_block_title),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(contentPadding = listPadding(padding)) {
            item(key = "device") {
                ListSection(title = stringResource(R.string.tag_block_device)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextField(
                                state = input,
                                label = stringResource(R.string.tag_block_custom_hint),
                                useLabelAsPlaceholder = true,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                onKeyboardAction = { add() },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(text = stringResource(R.string.tag_block_add), onClick = add, enabled = input.text.isNotBlank())
                        }
                        if (words.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                words.forEach { word -> BlockChip("$word  ×", on = false, onClick = { blocked.remove(word) }) }
                            }
                        }
                        Hint(stringResource(R.string.tag_block_device_hint))
                    }
                }
            }
            item(key = "account") {
                ListSection(title = stringResource(R.string.tag_block_account)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (account == null) {
                            Hint(stringResource(R.string.signin_msg_block))
                        } else {
                            AccountTagBlock(account.id, snackbar)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountTagBlock(accountId: String, snackbar: SnackbarHostState) {
    val viewModel = appViewModel(key = "tag-block:$accountId") { TagBlockViewModel(member) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    MessageEffect(viewModel.messages, snackbar)
    when (val current = state) {
        Loadable.Loading -> Box(Modifier.fillMaxWidth().height(96.dp)) { CenterLoading() }
        is Loadable.Failed -> {
            Hint(errorText(current.message))
            TextButton(text = stringResource(R.string.retry), onClick = viewModel::reload, modifier = Modifier.fillMaxWidth())
        }
        is Loadable.Ready -> {
            val block = current.value
            val canEdit = block.unlocked && block.editable
            Hint(
                when {
                    !block.unlocked -> block.lockReason?.takeIf { reason -> reason.any { it == ' ' || it.code > 127 } }
                        ?: stringResource(R.string.tag_block_locked, block.level ?: 0)
                    !block.editable -> block.nextEditableAt?.takeIf { it.isNotBlank() }
                        ?.let { stringResource(R.string.tag_block_next, it) }
                        ?: stringResource(R.string.tag_block_readonly)
                    else -> stringResource(R.string.tag_block_hint, selected.size)
                },
            )
            if (block.tags.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.alpha(if (canEdit) 1f else 0.5f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    block.tags.forEach { item ->
                        BlockChip(item.tag, on = item.tag in selected, onClick = if (canEdit) ({ viewModel.toggle(item.tag) }) else null)
                    }
                }
            }
            if (canEdit) {
                TextButton(
                    text = stringResource(R.string.save),
                    onClick = viewModel::save,
                    enabled = !saving,
                    variant = ButtonVariant.Primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text = text, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted)
}

@Composable
private fun BlockChip(text: String, on: Boolean, onClick: (() -> Unit)?) {
    Text(
        text = text,
        style = ZeroTheme.typography.label,
        color = if (on) ZeroTheme.colors.onAccent else ZeroTheme.colors.content,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (on) ZeroTheme.colors.accent else ZeroTheme.colors.content.copy(alpha = 0.06f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/** Tasks of the selected group. */
class TasksViewModel(private val member: MemberSource, private val userId: String) : MessageViewModel() {
    private val mutableKind = MutableStateFlow(TaskKind.Title)
    private val mutableState = MutableStateFlow<Loadable<TaskList>>(Loadable.Loading)

    val kind: StateFlow<TaskKind> = mutableKind.asStateFlow()
    val state: StateFlow<Loadable<TaskList>> = mutableState.asStateFlow()

    init {
        reload()
    }

    fun select(kind: TaskKind) {
        if (kind == mutableKind.value) return
        mutableKind.value = kind
        reload()
    }

    fun reload() {
        val kind = mutableKind.value
        mutableState.value = Loadable.Loading
        viewModelScope.launch {
            val result = when (val outcome = member.tasks(kind)) {
                is Outcome.Ok -> Loadable.Ready(outcome.value)
                is Outcome.Err -> Loadable.Failed(outcome.message)
            }
            if (mutableKind.value == kind) mutableState.value = result
        }
    }

    fun use(task: AccountTask) {
        val kind = mutableKind.value
        viewModelScope.launch {
            val outcome = member.applyTask(kind, userId, task.id)
            report(outcome)
            if (outcome is Outcome.Ok) reload()
        }
    }
}

/** Titles, badges and rewards of the account. */
@Composable
fun TasksScreen(onBack: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    MemberPage(stringResource(R.string.tasks_title), onBack, snackbar, feature = SignInFeature.Tasks) { padding, account ->
        val viewModel = appViewModel(key = "tasks:${account.id}") { TasksViewModel(member, account.id) }
        val kind by viewModel.kind.collectAsStateWithLifecycle()
        val state by viewModel.state.collectAsStateWithLifecycle()
        var confirm by remember { mutableStateOf<AccountTask?>(null) }
        MessageEffect(viewModel.messages, snackbar)
        val kinds = TaskKind.entries
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            TabRow(
                tabs = kinds.map { stringResource(taskKindLabel(it)) },
                selectedTabIndex = kinds.indexOf(kind),
                onTabSelected = { viewModel.select(kinds[it]) },
                modifier = Modifier.padding(vertical = 6.dp),
                contentPadding = PaddingValues(horizontal = BlockEdge),
            )
            LoadableContent(state, PaddingValues(), onRetry = viewModel::reload) { list ->
                LazyColumn(contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 16.dp)) {
                    if (list.message.isNotBlank()) {
                        item(key = "message") {
                            Text(
                                text = list.message,
                                style = ZeroTheme.typography.caption,
                                color = ZeroTheme.colors.contentMuted,
                                modifier = Modifier.padding(horizontal = TextEdge, vertical = 6.dp),
                            )
                        }
                    }
                    if (list.tasks.isEmpty()) item(key = "empty") { StateMessage(stringResource(R.string.empty_list)) }
                    if (list.tasks.isNotEmpty()) {
                        item(key = "tasks") {
                            ListCard(modifier = Modifier.padding(horizontal = BlockEdge, vertical = 6.dp)) {
                                list.tasks.forEach { task -> TaskRow(task, kind, onWear = { confirm = task }) }
                            }
                        }
                    }
                }
            }
        }
        confirm?.let { task ->
            ConfirmDialog(
                title = stringResource(R.string.tasks_wear),
                message = task.name,
                onDismiss = { confirm = null },
                onConfirm = {
                    confirm = null
                    viewModel.use(task)
                },
            )
        }
    }
}

/** Row of one task: titles and badges can be worn, coin and experience rows show their reward. */
@Composable
private fun TaskRow(task: AccountTask, kind: TaskKind, onWear: () -> Unit) {
    val wearable = kind == TaskKind.Title || kind == TaskKind.Badge
    val amount = task.content.toIntOrNull()
    ListRow(
        title = task.name,
        summary = when {
            !wearable && amount != null -> stringResource(
                if (kind == TaskKind.Coin) R.string.tasks_reward_coins else R.string.tasks_reward_exp,
                amount,
            )
            else -> task.content.ifBlank { null }
        },
        endActions = if (wearable) {
            { Badge(text = stringResource(if (task.done) R.string.tasks_done else R.string.tasks_todo), accent = task.done) }
        } else {
            null
        },
        onClick = if (wearable && task.done) onWear else null,
    )
}

private fun taskKindLabel(kind: TaskKind): Int = when (kind) {
    TaskKind.Title -> R.string.tasks_titles
    TaskKind.Badge -> R.string.tasks_badges
    TaskKind.Coin -> R.string.tasks_coins
    TaskKind.Exp -> R.string.tasks_exp
}

/** Years of the check-in history and the months of the selected one. */
class CheckInHistoryViewModel(
    private val member: MemberSource,
    private val userId: String,
    private val currentYear: Int = LocalDate.now().year,
) : MessageViewModel() {
    private val mutableYears = MutableStateFlow(listOf((currentYear - 1).toString(), currentYear.toString()))
    private val mutableYear = MutableStateFlow(currentYear.toString())
    private val mutableEvents = MutableStateFlow<Loadable<List<CheckInEvent>>>(Loadable.Loading)

    val years: StateFlow<List<String>> = mutableYears.asStateFlow()
    val year: StateFlow<String> = mutableYear.asStateFlow()
    val events: StateFlow<Loadable<List<CheckInEvent>>> = mutableEvents.asStateFlow()

    init {
        viewModelScope.launch {
            val listed = (member.checkInYears(userId) as? Outcome.Ok)?.value.orEmpty()
            if (listed.isNotEmpty()) mutableYears.value = (listed + currentYear.toString()).distinct().sorted()
        }
        reload()
    }

    fun select(year: String) {
        if (year == mutableYear.value) return
        mutableYear.value = year
        reload()
    }

    fun reload() {
        val year = mutableYear.value
        mutableEvents.value = Loadable.Loading
        viewModelScope.launch {
            val result = when (val outcome = member.checkInEvents(year)) {
                is Outcome.Ok -> Loadable.Ready(outcome.value)
                is Outcome.Err -> Loadable.Failed(outcome.message)
            }
            if (mutableYear.value == year) mutableEvents.value = result
        }
    }
}

/** Check-in days of this month and the monthly history by year. */
@Composable
fun CheckInHistoryScreen(onBack: () -> Unit) {
    MemberPage(stringResource(R.string.checkin_history_title), onBack, feature = SignInFeature.CheckIn) { padding, account ->
        val viewModel = appViewModel(key = "checkin-history:${account.id}") { CheckInHistoryViewModel(member, account.id) }
        val checkIn = appContainer().checkIn
        val current by checkIn.checkIn.collectAsStateWithLifecycle()
        val years by viewModel.years.collectAsStateWithLifecycle()
        val year by viewModel.year.collectAsStateWithLifecycle()
        val events by viewModel.events.collectAsStateWithLifecycle()
        LaunchedEffect(account.id) { checkIn.refresh() }
        LazyColumn(contentPadding = listPadding(padding)) {
            current.info?.let { info -> item(key = "month") { CurrentMonthCard(info) } }
            item(key = "years") {
                TabRow(
                    tabs = years,
                    selectedTabIndex = years.indexOf(year).coerceAtLeast(0),
                    onTabSelected = { viewModel.select(years[it]) },
                    modifier = Modifier.padding(vertical = 6.dp),
                    contentPadding = PaddingValues(horizontal = BlockEdge),
                )
            }
            when (val state = events) {
                Loadable.Loading -> item(key = "loading") { ListLoading() }
                is Loadable.Failed -> item(key = "error") { StateMessage(errorText(state.message), onRetry = viewModel::reload) }
                is Loadable.Ready -> {
                    if (state.value.isEmpty()) {
                        item(key = "empty") { StateMessage(stringResource(R.string.checkin_history_empty)) }
                    } else {
                        item(key = "rewards") { RewardCard(state.value) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrentMonthCard(info: DailyCheckIn) {
    ListSection(title = stringResource(R.string.checkin_this_month)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Hint(
                listOfNotNull(
                    stringResource(R.string.checkin_signed_days, info.days.count { it.signed }),
                    info.progress,
                ).joinToString(" · "),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                info.days.forEach { day ->
                    Text(
                        text = day.dayOfMonth?.toString() ?: day.label,
                        style = ZeroTheme.typography.caption,
                        fontWeight = if (day.bonus) FontWeight.Bold else FontWeight.Normal,
                        color = if (day.signed) ZeroTheme.colors.onAccent else ZeroTheme.colors.contentMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .width(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (day.signed) ZeroTheme.colors.accent else ZeroTheme.colors.outline.copy(alpha = 0.15f))
                            .padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/** Full attendance rewards of one year, one cell per month. */
@Composable
private fun RewardCard(events: List<CheckInEvent>) {
    ListSection(title = stringResource(R.string.checkin_rewards)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            events.chunked(RewardColumns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { RewardCell(it, Modifier.weight(1f)) }
                    repeat(RewardColumns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun RewardCell(event: CheckInEvent, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val box = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp))
        if (event.imageUrl != null) {
            RemoteImage(event.imageUrl, box)
        } else {
            Box(box.background(ZeroTheme.colors.content.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
                Hint(stringResource(R.string.checkin_history_missed))
            }
        }
        Hint(stringResource(R.string.checkin_history_month, event.month))
    }
}

private const val RewardColumns = 4
