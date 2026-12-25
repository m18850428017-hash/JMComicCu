package com.jmcomiccu.feature.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.jmcomiccu.R
import com.jmcomiccu.comic.ContentLanguage
import com.jmcomiccu.comic.DailyDay
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.UserAccount
import com.jmcomiccu.core.vector
import com.jmcomiccu.feature.main.ScrollToTopEffect
import com.jmcomiccu.data.CheckInState
import com.jmcomiccu.feature.account.LoginDialog
import com.jmcomiccu.feature.account.appAccount
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.main.MainTab
import com.jmcomiccu.feature.main.navLayout
import com.jmcomiccu.feature.settings.LocalAppController
import com.jmcomiccu.feature.settings.observe
import com.jmcomiccu.feature.stats.ReadingTimeCard
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.ArrowPreference
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.DropdownPreference
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.IconHue
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.PreferenceIcon
import com.zeroui.kit.components.SettingIcon
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.ZeroPage
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.datetime.LocalDate
import com.jmcomiccu.platform.todayLocalDate
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.Blocklist
import top.yukonga.miuix.kmp.icon.symbol.LikeSelected
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.icon.symbol.Tasks
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.Date
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.Gift
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Power
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.Recent
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Router
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.SharedMembers
import top.yukonga.miuix.kmp.icon.symbol.Tags
import top.yukonga.miuix.kmp.icon.symbol.Translate

/** Icons of the Mine tab entries. */
private object MineIcons {
    val favorites = SettingIcon({ MiuixIcons.Symbol.Favorites.vector() }, { MiuixIcons.Symbol.FavoritesFill.vector() }, IconHue.Pink)
    val history = SettingIcon({ MiuixIcons.Symbol.Recent.vector() }, { MiuixIcons.Symbol.Recent.vector() }, IconHue.Blue)
    val checkIn = SettingIcon({ MiuixIcons.Symbol.Date.vector() }, { MiuixIcons.Symbol.Date.vector() }, IconHue.Orange)
    val language = SettingIcon({ MiuixIcons.Symbol.Translate.vector() }, { MiuixIcons.Symbol.Translate.vector() }, IconHue.Indigo)
    val logout = SettingIcon({ MiuixIcons.Symbol.Power.vector() }, { MiuixIcons.Symbol.Power.vector() }, IconHue.Red)
    val lines = SettingIcon({ MiuixIcons.Symbol.Router.vector() }, { MiuixIcons.Symbol.Router.vector() }, IconHue.Teal)
    val autoCheckIn = SettingIcon({ MiuixIcons.Symbol.Alarm.vector() }, { MiuixIcons.Symbol.Alarm.vector() }, IconHue.Amber)
    val downloads = SettingIcon({ MiuixIcons.Symbol.Download.vector() }, { MiuixIcons.Symbol.Download.vector() }, IconHue.Green)
    val bookshelf = SettingIcon({ MiuixIcons.Symbol.Book.vector() }, { MiuixIcons.Symbol.Book.vector() }, IconHue.Purple)
    val notifications = SettingIcon({ MiuixIcons.Symbol.Notifications.vector() }, { MiuixIcons.Symbol.Notifications.vector() }, IconHue.Red)
    val together = SettingIcon({ MiuixIcons.Symbol.SharedMembers.vector() }, { MiuixIcons.Symbol.SharedMembers.vector() }, IconHue.Green)
    val tags = SettingIcon({ MiuixIcons.Symbol.Tags.vector() }, { MiuixIcons.Symbol.Tags.vector() }, IconHue.Teal)
    val tracking = SettingIcon({ MiuixIcons.Symbol.Update.vector() }, { MiuixIcons.Symbol.Update.vector() }, IconHue.Orange)
    val tasks = SettingIcon({ MiuixIcons.Symbol.Tasks.vector() }, { MiuixIcons.Symbol.Tasks.vector() }, IconHue.Amber)
    val checkInHistory = SettingIcon({ MiuixIcons.Symbol.Months.vector() }, { MiuixIcons.Symbol.Months.vector() }, IconHue.Blue)
    val tagBlock = SettingIcon({ MiuixIcons.Symbol.Blocklist.vector() }, { MiuixIcons.Symbol.Blocklist.vector() }, IconHue.Gray)
    val interests = SettingIcon({ MiuixIcons.Symbol.LikeSelected.vector() }, { MiuixIcons.Symbol.LikeSelected.vector() }, IconHue.Pink)
}

private val CardPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
private val HeaderShape = RoundedCornerShape(20.dp)

/** Mine tab: profile, account statistics, library shortcuts, check-in and reading preferences. */
@Composable
fun MineScreen(bottomPadding: Dp, onNavigate: (AppRoute) -> Unit) {
    val controller = LocalAppController.current
    val language = controller.observe { it.contentLanguage }
    val languages = ContentLanguage.entries
    val account = appAccount()
    val container = appContainer()
    val checkInSource = container.checkIn
    val checkIn by checkInSource.checkIn.collectAsStateWithLifecycle()
    val records by container.history.records.collectAsStateWithLifecycle()
    val downloads by container.downloads.albums.collectAsStateWithLifecycle()
    val shelf by container.bookshelf.shelf.collectAsStateWithLifecycle()
    val readingLog by container.readingTime.log.collectAsStateWithLifecycle()
    val shelfTabHidden = controller.observe { MainTab.Shelf in it.navLayout().hidden }
    val autoCheckIn = controller.observe { it.autoCheckIn }
    var showLogin by rememberSaveable { mutableStateOf(false) }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    var showCalendar by rememberSaveable { mutableStateOf(false) }
    val room by container.together.room.collectAsStateWithLifecycle()
    val unread by produceState<Int?>(null, account?.id) {
        value = if (account == null) null else (container.member.unreadCount() as? Outcome.Ok)?.value
    }

    var topRequests by remember { mutableIntStateOf(0) }
    ScrollToTopEffect(MainTab.Mine) { topRequests++ }

    ZeroPage(
        title = stringResource(R.string.tab_mine),
        bottomInset = bottomPadding,
        topRequests = topRequests,
        actions = {
            IconButton(onClick = { onNavigate(AppRoute.AppSettings) }) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Settings.vector(),
                    contentDescription = stringResource(R.string.app_settings),
                    tint = ZeroTheme.colors.content,
                )
            }
        },
    ) {
        item(key = "profile") {
            ProfileHeader(account, onLogin = { showLogin = true })
        }
        item(key = "stats") { StatsCard(account) }
        item(key = "library") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(CardPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ShortcutCard(
                    icon = MineIcons.favorites,
                    title = stringResource(R.string.favorites_title),
                    summary = account?.favoriteCount?.let { stringResource(R.string.mine_favorites_count, it) }
                        ?: stringResource(R.string.mine_favorites_short),
                    onClick = { onNavigate(AppRoute.Favorites) },
                    modifier = Modifier.weight(1f),
                )
                ShortcutCard(
                    icon = MineIcons.history,
                    title = stringResource(R.string.history_title),
                    summary = if (records.isEmpty()) {
                        stringResource(R.string.mine_history_none)
                    } else {
                        stringResource(R.string.mine_history_count, records.size)
                    },
                    onClick = { onNavigate(AppRoute.History) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item(key = "readingTime") {
            ReadingTimeCard(
                repository = container.readingTime,
                log = readingLog,
                onClick = { onNavigate(AppRoute.ReadingStats) },
                modifier = Modifier.fillMaxWidth().padding(CardPadding),
            )
        }
        item(key = "checkIn") {
            CheckInCard(
                signedIn = account != null,
                state = checkIn,
                onLogin = { showLogin = true },
                onCheckIn = checkInSource::checkIn,
                onRetry = checkInSource::refresh,
                onOpenCalendar = { showCalendar = true },
            )
        }
        item(key = "community") {
            ListSection(title = stringResource(R.string.mine_community)) {
                ArrowPreference(
                    title = stringResource(R.string.together_title),
                    summary = room?.let { stringResource(R.string.together_in_room, it.members.size) }
                        ?: stringResource(R.string.together_mine_summary),
                    startAction = { PreferenceIcon(MineIcons.together) },
                    onClick = { onNavigate(AppRoute.Together) },
                )
                ArrowPreference(
                    title = stringResource(R.string.notifications_title),
                    summary = unread?.takeIf { it > 0 }?.let { stringResource(R.string.mine_notifications_unread, it) }
                        ?: stringResource(R.string.mine_notifications_summary),
                    startAction = { PreferenceIcon(MineIcons.notifications) },
                    onClick = { onNavigate(AppRoute.Notifications) },
                )
                ArrowPreference(
                    title = stringResource(R.string.tags_title),
                    summary = stringResource(R.string.mine_tags_summary),
                    startAction = { PreferenceIcon(MineIcons.tags) },
                    onClick = { onNavigate(AppRoute.TagFavorites) },
                )
                ArrowPreference(
                    title = stringResource(R.string.tracking_title),
                    summary = stringResource(R.string.mine_tracking_summary),
                    startAction = { PreferenceIcon(MineIcons.tracking) },
                    onClick = { onNavigate(AppRoute.Tracking) },
                )
            }
        }
        item(key = "tools") {
            ListSection(title = stringResource(R.string.mine_tools)) {
                ArrowPreference(
                    title = stringResource(R.string.tasks_title),
                    summary = stringResource(R.string.mine_tasks_summary),
                    startAction = { PreferenceIcon(MineIcons.tasks) },
                    onClick = { onNavigate(AppRoute.Tasks) },
                )
                ArrowPreference(
                    title = stringResource(R.string.checkin_history_title),
                    summary = stringResource(R.string.mine_checkin_history_summary),
                    startAction = { PreferenceIcon(MineIcons.checkInHistory) },
                    onClick = { onNavigate(AppRoute.CheckInHistory) },
                )
                ArrowPreference(
                    title = stringResource(R.string.tag_block_title),
                    summary = stringResource(R.string.mine_tag_block_summary),
                    startAction = { PreferenceIcon(MineIcons.tagBlock) },
                    onClick = { onNavigate(AppRoute.TagBlock) },
                )
            }
        }
        item(key = "local") {
            ListSection(title = stringResource(R.string.mine_local)) {
                if (shelfTabHidden) {
                    ArrowPreference(
                        title = stringResource(R.string.shelf_title),
                        summary = when {
                            shelf.updateCount > 0 -> stringResource(R.string.shelf_updates, shelf.updateCount)
                            shelf.albums.isEmpty() -> stringResource(R.string.mine_shelf_none)
                            else -> stringResource(R.string.shelf_count, shelf.albums.size)
                        },
                        startAction = { PreferenceIcon(MineIcons.bookshelf) },
                        onClick = { onNavigate(AppRoute.Bookshelf) },
                    )
                }
                val waiting = downloads.sumOf { album -> album.chapters.count { it.waiting } }
                ArrowPreference(
                    title = stringResource(R.string.downloads_title),
                    summary = when {
                        waiting > 0 -> stringResource(R.string.mine_downloads_waiting, waiting)
                        downloads.isEmpty() -> stringResource(R.string.mine_downloads_none)
                        else -> stringResource(R.string.mine_downloads_count, downloads.size)
                    },
                    startAction = { PreferenceIcon(MineIcons.downloads) },
                    onClick = { onNavigate(AppRoute.Downloads) },
                )
            }
        }
        item(key = "preferences") {
            ListSection(title = stringResource(R.string.mine_preferences)) {
                ArrowPreference(
                    title = stringResource(R.string.lines_title),
                    summary = stringResource(R.string.lines_summary),
                    startAction = { PreferenceIcon(MineIcons.lines) },
                    onClick = { onNavigate(AppRoute.Lines) },
                )
                ArrowPreference(
                    title = stringResource(R.string.interests_title),
                    summary = stringResource(R.string.mine_interests_summary),
                    startAction = { PreferenceIcon(MineIcons.interests) },
                    onClick = { onNavigate(AppRoute.Interests) },
                )
                SwitchPreference(
                    checked = autoCheckIn,
                    onCheckedChange = controller::setAutoCheckIn,
                    title = stringResource(R.string.auto_checkin),
                    summary = stringResource(R.string.auto_checkin_summary),
                    startAction = { PreferenceIcon(MineIcons.autoCheckIn) },
                )
                DropdownPreference(
                    title = stringResource(R.string.content_language),
                    summary = stringResource(R.string.content_language_summary),
                    startAction = { PreferenceIcon(MineIcons.language) },
                    items = listOf(
                        stringResource(R.string.content_language_simplified),
                        stringResource(R.string.content_language_traditional),
                    ),
                    selectedIndex = languages.indexOf(language),
                    onSelectedIndexChange = { controller.setContentLanguage(languages[it]) },
                )
            }
        }
        if (account != null) {
            item(key = "logout") {
                ListSection(title = stringResource(R.string.mine_account)) {
                    ArrowPreference(
                        title = stringResource(R.string.mine_logout),
                        startAction = { PreferenceIcon(MineIcons.logout) },
                        summary = account.username,
                        onClick = { confirmLogout = true },
                    )
                }
            }
        }
    }

    if (showLogin) LoginDialog(onDismiss = { showLogin = false })
    if (showCalendar && account != null && checkIn.info != null) {
        CheckInCalendarSheet(
            state = checkIn,
            today = todayLocalDate(),
            makeUpDate = checkInSource::makeUpDate,
            onMakeUp = checkInSource::makeUp,
            onDismiss = { showCalendar = false },
        )
    }
    if (confirmLogout) {
        ConfirmDialog(
            title = stringResource(R.string.mine_logout),
            message = stringResource(R.string.mine_logout_message),
            onDismiss = { confirmLogout = false },
            onConfirm = {
                confirmLogout = false
                container.account.logout()
            },
        )
    }
}

@Composable
private fun ProfileHeader(account: UserAccount?, onLogin: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(HeaderShape)
            .then(if (account == null) Modifier.clickable(onClick = onLogin) else Modifier)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Avatar(account, Modifier.size(72.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = account?.username ?: stringResource(R.string.mine_signed_out),
                style = ZeroTheme.typography.headline,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (account == null) {
                    stringResource(R.string.mine_signed_out_summary)
                } else {
                    listOfNotNull(account.level?.let { "Lv.$it" }, account.levelName).joinToString(" · ")
                        .ifEmpty { stringResource(R.string.mine_signed_in) }
                },
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Avatar(account: UserAccount?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (account == null) ZeroTheme.colors.card else ZeroTheme.colors.accentContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (account == null) {
            Icon(
                imageVector = MiuixIcons.Symbol.Profile.vector(),
                contentDescription = null,
                tint = ZeroTheme.colors.contentMuted,
                modifier = Modifier.size(34.dp),
            )
        } else {
            Text(
                text = account.username.take(1).uppercase(),
                style = ZeroTheme.typography.headline,
                fontWeight = FontWeight.SemiBold,
                color = ZeroTheme.colors.onAccentContainer,
            )
            if (account.avatarUrl != null) {
                AsyncImage(
                    model = account.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
    }
}

@Composable
private fun StatsCard(account: UserAccount?) {
    val none = "-"
    Card(
        modifier = Modifier.fillMaxWidth().padding(CardPadding),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            StatColumn(account?.level?.let { "Lv.$it" } ?: none, stringResource(R.string.mine_level), Modifier.weight(1f))
            StatColumn(account?.coins?.toString() ?: none, stringResource(R.string.mine_coins), Modifier.weight(1f))
            StatColumn(account?.favoriteCount?.toString() ?: none, stringResource(R.string.favorites_title), Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        val exp = account?.exp
        val next = account?.nextLevelExp?.takeIf { it > 0 }
        ProgressRow(
            label = stringResource(R.string.mine_exp),
            value = if (exp != null && next != null) "$exp / $next" else none,
            fraction = if (exp != null && next != null) exp.toFloat() / next else 0f,
        )
        Spacer(Modifier.height(14.dp))
        val count = account?.favoriteCount
        val limit = account?.favoriteLimit?.takeIf { it > 0 }
        ProgressRow(
            label = stringResource(R.string.mine_favorite_capacity),
            value = if (count != null && limit != null) "$count / $limit" else none,
            fraction = if (count != null && limit != null) count.toFloat() / limit else 0f,
        )
    }
}

@Composable
private fun StatColumn(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = value, style = ZeroTheme.typography.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(text = label, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted, maxLines = 1)
    }
}

@Composable
private fun ProgressRow(label: String, value: String, fraction: Float) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, style = ZeroTheme.typography.label)
        Spacer(Modifier.weight(1f))
        Text(text = value, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted)
    }
    Spacer(Modifier.height(8.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(ZeroTheme.colors.outline.copy(alpha = 0.2f)),
    ) {
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(ZeroTheme.colors.accent),
            )
        }
    }
}

/** Square-ish entry card with an icon, a title and a one-line summary. */
@Composable
private fun ShortcutCard(icon: SettingIcon, title: String, summary: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        onClick = onClick,
    ) {
        PreferenceIcon(icon)
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            style = ZeroTheme.typography.body,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = summary,
            style = ZeroTheme.typography.caption,
            color = ZeroTheme.colors.contentMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CheckInCard(
    signedIn: Boolean,
    state: CheckInState,
    onLogin: () -> Unit,
    onCheckIn: () -> Unit,
    onRetry: () -> Unit,
    onOpenCalendar: () -> Unit,
) {
    val info = state.info
    Card(
        modifier = Modifier.fillMaxWidth().padding(CardPadding),
        contentPadding = PaddingValues(16.dp),
        onClick = if (signedIn && info != null) onOpenCalendar else null,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PreferenceIcon(MineIcons.checkIn)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.checkin_title),
                    style = ZeroTheme.typography.body,
                    fontWeight = FontWeight.SemiBold,
                )
                val summary = when {
                    !signedIn -> stringResource(R.string.checkin_login)
                    info != null -> listOfNotNull(info.eventName.ifBlank { null }, info.progress).joinToString(" · ")
                    state.loading -> stringResource(R.string.checkin_loading)
                    state.error != null -> state.error.ifBlank { stringResource(R.string.load_failed) }
                    else -> stringResource(R.string.checkin_none)
                }
                if (summary.isNotEmpty()) {
                    Text(
                        text = summary,
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.contentMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                state.message?.takeIf { signedIn && it.isNotBlank() }?.let { message ->
                    Text(
                        text = if (state.automatic) stringResource(R.string.auto_checkin_message, message) else message,
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.contentMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            when {
                !signedIn -> Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(ZeroTheme.colors.page)
                        .clickable(onClick = onLogin),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Profile.vector(),
                        contentDescription = stringResource(R.string.login_submit),
                        tint = ZeroTheme.colors.contentMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                state.busy || (state.loading && info == null) -> LoadingIndicator()
                info != null && info.signedToday -> CheckInIconButton(
                    icon = MiuixIcons.Symbol.Ok.vector(),
                    description = stringResource(R.string.checkin_done),
                    onClick = null,
                )
                info != null -> CheckInIconButton(
                    icon = MiuixIcons.Symbol.Gift.vector(),
                    description = stringResource(R.string.checkin_action),
                    onClick = onCheckIn,
                )
                state.error != null -> TextButton(text = stringResource(R.string.retry), onClick = onRetry)
            }
        }
        val days = if (signedIn) recentDays(info?.days.orEmpty(), todayLocalDate().dayOfMonth) else emptyList()
        if (days.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                days.forEach { DayDot(it) }
            }
            Text(
                text = stringResource(R.string.checkin_open_calendar),
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

/** Round icon button of the check-in card; a null [onClick] shows the finished state. */
@Composable
private fun CheckInIconButton(icon: ImageVector, description: String, onClick: (() -> Unit)?) {
    val done = onClick == null
    IconButton(
        onClick = onClick ?: {},
        enabled = !done,
        backgroundColor = if (done) Color.Transparent else ZeroTheme.colors.accentContainer,
        cornerRadius = 16.dp,
        minWidth = 32.dp,
        minHeight = 32.dp,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = ZeroTheme.colors.accent,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun DayDot(day: DailyDay) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .then(
                    if (day.signed) {
                        Modifier.background(ZeroTheme.colors.accent)
                    } else {
                        Modifier.border(1.5.dp, ZeroTheme.colors.outline.copy(alpha = 0.5f), CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (day.signed) "✓" else if (day.bonus) "★" else "",
                style = ZeroTheme.typography.caption,
                fontWeight = FontWeight.SemiBold,
                color = if (day.signed) ZeroTheme.colors.onAccent else ZeroTheme.colors.accent,
            )
        }
        Text(text = day.label, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted)
    }
}

private const val VisibleDays = 7

/** The [VisibleDays] days of [days] that end at [today], or the last ones when today is not listed. */
internal fun recentDays(days: List<DailyDay>, today: Int): List<DailyDay> {
    val end = days.indexOfLast { it.dayOfMonth == today }
    if (end < 0) return days.takeLast(VisibleDays)
    return days.subList((end + 1 - VisibleDays).coerceAtLeast(0), end + 1)
}
