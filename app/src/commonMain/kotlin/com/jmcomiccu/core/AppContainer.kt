package com.jmcomiccu.core

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.jmcomiccu.BuildConfig
import com.jmcomiccu.comic.AccountSource
import com.jmcomiccu.comic.ComicRepository
import com.jmcomiccu.comic.ComicService
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.CoverHeaderMap
import com.jmcomiccu.comic.ExploreSource
import com.jmcomiccu.comic.LineSource
import com.jmcomiccu.comic.MemberSource
import com.jmcomiccu.comic.createComicCore
import com.jmcomiccu.data.AccountRepository
import com.jmcomiccu.data.BlockedWords
import com.jmcomiccu.data.CheckInRepository
import com.jmcomiccu.data.FileTextStore
import com.jmcomiccu.data.KeystoreCredentialVault
import com.jmcomiccu.data.MemoryCredentialVault
import com.jmcomiccu.data.NovelProgressRepository
import com.jmcomiccu.data.ReadingHistoryRepository
import com.jmcomiccu.data.SettingsRepository
import com.jmcomiccu.data.SharedPreferencesSettingsStorage
import com.jmcomiccu.data.SharedPreferencesTextStore
import com.jmcomiccu.data.TextStore
import com.jmcomiccu.data.backup.BackupManager
import com.jmcomiccu.data.download.DownloadExporter
import com.jmcomiccu.data.download.DownloadRepository
import com.jmcomiccu.data.download.DownloadService
import com.jmcomiccu.data.download.HttpPageFetcher
import com.jmcomiccu.data.download.NetworkMonitor
import com.jmcomiccu.data.feed.FeedRepository
import com.jmcomiccu.data.feed.TasteRepository
import com.jmcomiccu.data.shelf.BookshelfRepository
import com.jmcomiccu.data.stats.ReadingTimeRepository
import com.jmcomiccu.data.together.InviteClipboard
import com.jmcomiccu.data.together.TogetherRepository
import com.jmcomiccu.data.together.UdpPeerNetwork
import com.jmcomiccu.data.together.WebSocketRoomTransport
import com.jmcomiccu.feature.widget.ShelfWidget
import com.jmcomiccu.feature.widget.shelfWidgetSummary
import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.AppEnvironment
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.runtime.JmxCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Process-wide dependency graph; initialized once by the iOS entry point. */
object AppGraph {
    lateinit var container: AppContainer
        private set

    fun init(context: AppContext): AppContainer {
        if (!::container.isInitialized) container = AppContainer(context)
        return container
    }
}

/** Application-wide dependencies. */
class AppContainer(context: AppContext) {
    private val appContext = context.applicationContext

    val settings: SettingsRepository by lazy {
        SettingsRepository(SharedPreferencesSettingsStorage(appContext)) {
            AppEnvironment.log("Settings", "Stored settings were unreadable; defaults loaded", it)
        }
    }
    val comicCore: JmxCore by lazy {
        createComicCore(appContext) { settings.settings.value.contentLanguage }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val blockedWords: BlockedWords by lazy {
        BlockedWords(SharedPreferencesTextStore(appContext, UserPreferences, "blocked_words"))
    }
    private val service: ComicService by lazy {
        ComicRepository(
            core = comicCore,
            shuntStore = SharedPreferencesTextStore(appContext, UserPreferences, "image_shunt"),
            blockedWords = { blockedWords.words.value },
        ).also { repository ->
            repository.reauthenticate = { account.refreshSession() }
        }
    }
    val comics: ComicSource get() = service
    val accountSource: AccountSource get() = service
    val lines: LineSource get() = service
    val explore: ExploreSource get() = service
    val member: MemberSource get() = service
    val taste: TasteRepository by lazy {
        TasteRepository(FileTextStore(appContext.filesDir.child("taste_profile.json")), scope, saveDelayMillis = 800L)
    }
    val feed: FeedRepository by lazy { FeedRepository(service, service, taste) }
    val account: AccountRepository by lazy {
        AccountRepository(
            source = service,
            store = SharedPreferencesTextStore(appContext, UserPreferences, "account"),
            vault = if (BuildConfig.DEMO_DATA) MemoryCredentialVault() else KeystoreCredentialVault(SharedPreferencesTextStore(appContext, UserPreferences, "credentials")),
            refreshedAt = SharedPreferencesTextStore(appContext, UserPreferences, "session_refreshed_at"),
        )
    }
    val checkIn: CheckInRepository by lazy {
        CheckInRepository(
            source = service,
            account = account,
            autoEnabled = settings.settings.map { it.autoCheckIn },
            autoStore = SharedPreferencesTextStore(appContext, UserPreferences, "auto_check_in"),
            scope = scope,
        )
    }
    val downloads: DownloadRepository by lazy {
        val root = appContext.filesDir.child("downloads")
        DownloadRepository(
            source = service,
            fetcher = HttpPageFetcher { comicCore.imageHttpClient },
            root = root,
            index = FileTextStore(root.child("index.json")),
            scope = scope,
            pageConcurrency = { settings.settings.value.download.concurrency },
            coverHeaders = CoverHeaderMap,
            networkAllowed = combine(settings.settings.map { it.download.wifiOnly }, network.unmetered) { wifiOnly, unmetered ->
                !wifiOnly || unmetered
            }.stateIn(scope, SharingStarted.Eagerly, !settings.settings.value.download.wifiOnly || network.unmetered.value),
        ).also { DownloadService.watch(appContext, it, scope) }
    }
    val network: NetworkMonitor by lazy { NetworkMonitor() }
    val exporter: DownloadExporter by lazy { DownloadExporter(appContext, downloads, scope) }
    val bookshelf: BookshelfRepository by lazy {
        BookshelfRepository(service, bookshelfStore(appContext), scope).also { repository ->
            scope.launch {
                repository.shelf.map(::shelfWidgetSummary).distinctUntilChanged().collect { ShelfWidget.update(appContext, it) }
            }
        }
    }
    val history: ReadingHistoryRepository by lazy {
        ReadingHistoryRepository(SharedPreferencesTextStore(appContext, UserPreferences, "reading_history"))
    }
    val novelProgress: NovelProgressRepository by lazy {
        NovelProgressRepository(SharedPreferencesTextStore(appContext, UserPreferences, "novel_progress"))
    }
    val readingTime: ReadingTimeRepository by lazy {
        ReadingTimeRepository(FileTextStore(appContext.filesDir.child("reading_time.json")), scope)
    }
    val together: TogetherRepository by lazy {
        TogetherRepository(
            transport = WebSocketRoomTransport(),
            savedStore = SharedPreferencesTextStore(appContext, UserPreferences, "together_room"),
            nameStore = SharedPreferencesTextStore(appContext, UserPreferences, "together_name"),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)),
            peerNetwork = UdpPeerNetwork(),
            routeStore = SharedPreferencesTextStore(appContext, UserPreferences, "together_route"),
        )
    }
    val invites: InviteClipboard by lazy {
        InviteClipboard(appContext, SharedPreferencesTextStore(appContext, UserPreferences, "together_clip"))
    }
    val backup: BackupManager by lazy {
        BackupManager(settings, bookshelf, history, taste, appVersion = BuildConfig.VERSION_NAME, readingTime = readingTime)
    }
}

private const val UserPreferences = "user_data"

/** Store of the bookshelf, also read by the home screen widget. */
internal fun bookshelfStore(context: AppContext): TextStore = SharedPreferencesTextStore(context, UserPreferences, "bookshelf")

/** Returns the [VM] of the current store owner, creating it from the [AppContainer]. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    key: String? = null,
    crossinline create: AppContainer.() -> VM,
): VM {
    val container = AppGraph.container
    return viewModel<VM>(
        key = key,
        factory = viewModelFactory {
            initializer { container.create() }
        },
    )
}
