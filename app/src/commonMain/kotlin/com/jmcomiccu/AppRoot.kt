package com.jmcomiccu

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.jmcomiccu.feature.comic.CoverHero
import com.jmcomiccu.feature.comic.CoverHeroOverlay
import com.jmcomiccu.feature.comic.LocalCoverHero
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.components.readablePadding
import com.zeroui.kit.motion.ZeroMotion
import com.zeroui.kit.theme.LocalTopBarBlur
import com.zeroui.kit.navigation.PageTransition
import com.zeroui.kit.navigation.ZeroNavHost
import com.zeroui.kit.navigation.page
import com.zeroui.kit.navigation.pushUnique
import com.jmcomiccu.feature.account.FavoritesScreen
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.account.HistoryScreen
import com.jmcomiccu.feature.agreement.AgreementGate
import com.jmcomiccu.feature.setup.AppearanceSetup
import com.jmcomiccu.feature.community.CommentsScreen
import com.jmcomiccu.feature.community.NotificationsScreen
import com.jmcomiccu.feature.community.TagFavoritesScreen
import com.jmcomiccu.feature.agreement.AgreementPage
import com.jmcomiccu.feature.detail.DetailScreen
import com.jmcomiccu.feature.downloads.DownloadAlbumScreen
import com.jmcomiccu.feature.downloads.DownloadSettingsScreen
import com.jmcomiccu.feature.downloads.DownloadsScreen
import com.jmcomiccu.feature.lines.LinesScreen
import com.jmcomiccu.feature.main.MainScreen
import com.jmcomiccu.feature.reader.ReaderScreen
import com.jmcomiccu.feature.search.SearchScreen
import com.jmcomiccu.feature.settings.AboutPage
import com.jmcomiccu.feature.settings.AppSettingsPage
import com.jmcomiccu.feature.settings.BackupPage
import com.jmcomiccu.feature.settings.ContributorsPage
import com.jmcomiccu.feature.settings.GlassIntensityPage
import com.jmcomiccu.feature.settings.HomeBackgroundPage
import com.jmcomiccu.feature.settings.LocalAppController
import com.jmcomiccu.feature.settings.LicensesPage
import com.jmcomiccu.feature.settings.NavTabsPage
import com.jmcomiccu.feature.settings.ThemeSettingsPage
import com.jmcomiccu.feature.shelf.BookshelfScreen
import com.jmcomiccu.feature.shelf.ShelfGroupsScreen
import com.jmcomiccu.feature.category.FeaturedScreen
import com.jmcomiccu.feature.category.LatestScreen
import com.jmcomiccu.feature.category.RandomScreen
import com.jmcomiccu.feature.category.SerialsScreen
import com.jmcomiccu.feature.category.WeekScreen
import com.jmcomiccu.feature.discover.RankingScreen
import com.jmcomiccu.feature.explore.ArticleScreen
import com.jmcomiccu.feature.explore.ArticlesScreen
import com.jmcomiccu.feature.explore.CheckInHistoryScreen
import com.jmcomiccu.feature.explore.CreatorAuthorScreen
import com.jmcomiccu.feature.explore.CreatorWorkScreen
import com.jmcomiccu.feature.explore.CreatorsScreen
import com.jmcomiccu.feature.explore.InterestsScreen
import com.jmcomiccu.feature.explore.NovelScreen
import com.jmcomiccu.feature.explore.NovelsScreen
import com.jmcomiccu.feature.explore.TagBlockScreen
import com.jmcomiccu.feature.explore.TasksScreen
import com.jmcomiccu.feature.explore.TrackingScreen
import com.jmcomiccu.feature.stats.ReadingStatsScreen
import com.jmcomiccu.navigation.AppRoute
import com.jmcomiccu.navigation.LocalNavigate
import com.jmcomiccu.feature.account.RegisterScreen
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.nav.core.NavController
import top.yukonga.miuix.kmp.nav.core.rememberNavController
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.jmcomiccu.feature.account.appAccount
import com.jmcomiccu.feature.reader.NovelReaderScreen
import com.jmcomiccu.feature.together.ClipboardInviteEffect
import com.jmcomiccu.feature.together.TogetherScreen
import com.jmcomiccu.feature.together.TogetherSheet
import com.jmcomiccu.feature.together.rememberOpenRoomBook
import com.jmcomiccu.feature.together.roomEndText

/** First-launch stages before the main navigation graph. */
private enum class RootStage { Agreement, Setup, App }

/** Shows the user agreement until it is accepted, then the first-launch appearance setup, then the main navigation graph. */
@Composable
fun AppRoot(agreementAccepted: Boolean, setupPending: Boolean, pageTransition: PageTransition) {
    val controller = LocalAppController.current
    val activity = LocalActivity.current
    val stage = when {
        !agreementAccepted -> RootStage.Agreement
        setupPending -> RootStage.Setup
        else -> RootStage.App
    }
    AnimatedContent(
        targetState = stage,
        transitionSpec = { ZeroMotion.crossFade() },
        label = "appRoot",
    ) { current ->
        when (current) {
            RootStage.Agreement -> AgreementGate(onAccept = controller::acceptAgreement, onDecline = { activity?.finish() })
            RootStage.Setup -> AppearanceSetup(onDone = controller::finishSetup)
            RootStage.App -> AppNavGraph(pageTransition)
        }
    }
}

@Composable
private fun AppNavGraph(pageTransition: PageTransition) {
    val controller = rememberNavController<AppRoute>(AppRoute.Main)
    val container = appContainer()
    val checkIn = container.checkIn
    val bookshelf = container.bookshelf
    LifecycleStartEffect(checkIn, bookshelf) {
        checkIn.onForeground()
        bookshelf.onForeground()
        onStopOrDispose {}
    }
    val together = container.together
    val context = LocalContext.current
    LifecycleStartEffect(together) {
        together.onForeground()
        onStopOrDispose { together.onBackground() }
    }
    val username = appAccount()?.username
    LaunchedEffect(together, username) {
        if (username != null) together.setName(username)
    }
    LaunchedEffect(together) {
        together.ends.collect { Toast.makeText(context, roomEndText(it), Toast.LENGTH_LONG).show() }
    }
    val hero = remember { CoverHero() }
    val navigate: (AppRoute) -> Unit = remember(controller) { { route -> controller.pushUnique(route) } }
    CompositionLocalProvider(LocalCoverHero provides hero, LocalNavigate provides navigate) {
        Box(Modifier.fillMaxSize()) {
            AppPages(controller, pageTransition)
            CoverHeroOverlay(hero)
            var invite by rememberSaveable { mutableStateOf<String?>(null) }
            ClipboardInviteEffect { invite = it }
            invite?.let { code ->
                val openBook = rememberOpenRoomBook()
                TogetherSheet(
                    onDismiss = { invite = null },
                    invite = code,
                    onOpen = { book, spot ->
                        val reading = (controller.backStack.lastOrNull() as? AppRoute.Reader)?.albumId == book.albumId
                        if (reading) spot?.let(together::jumpTo) else openBook(book, spot)
                    },
                )
            }
        }
    }
}

@Composable
private fun AppPages(controller: NavController, pageTransition: PageTransition) {
    ZeroNavHost(
        controller = controller,
        transition = pageTransition,
    ) {
        page<AppRoute.Main>(controller) {
            MainScreen(
                // Main stays composed under pushed pages; this tells it when it is covered.
                isActive = controller.backStack.size == 1,
                onNavigate = { route -> controller.pushUnique(route) },
            )
        }
        page<AppRoute.AppSettings>(controller) {
            SettingsPage(controller, R.string.app_settings) { padding ->
                AppSettingsPage(
                    pad = padding,
                    onTheme = { controller.pushUnique(AppRoute.Theme) },
                    onAbout = { controller.pushUnique(AppRoute.About) },
                    onBackup = { controller.pushUnique(AppRoute.Backup) },
                )
            }
        }
        page<AppRoute.Theme>(controller) {
            SettingsPage(controller, R.string.theme_settings) { padding ->
                ThemeSettingsPage(
                    pad = padding,
                    onGlassIntensity = { controller.pushUnique(AppRoute.GlassIntensity) },
                    onNavTabs = { controller.pushUnique(AppRoute.NavTabs) },
                    onHomeBackground = { controller.pushUnique(AppRoute.HomeBackground) },
                )
            }
        }
        page<AppRoute.NavTabs>(controller) {
            SettingsPage(controller, R.string.nav_tabs_title) { padding -> NavTabsPage(padding) }
        }
        page<AppRoute.HomeBackground>(controller) {
            val snackbar = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()
            SettingsPage(controller, R.string.home_bg_title, snackbar) { padding ->
                HomeBackgroundPage(
                    pad = padding,
                    toast = { message -> scope.launch { snackbar.showSnackbar(message) } },
                )
            }
        }
        page<AppRoute.GlassIntensity>(controller) {
            SettingsPage(controller, R.string.glass_intensity) { padding -> GlassIntensityPage(padding) }
        }
        page<AppRoute.About>(controller) {
            CompositionLocalProvider(LocalTopBarBlur provides true) {
                SettingsPage(controller, R.string.about) { padding ->
                    AboutPage(
                        pad = padding,
                        onLicenses = { controller.pushUnique(AppRoute.Licenses) },
                        onContributors = { controller.pushUnique(AppRoute.Contributors) },
                        onAgreement = { controller.pushUnique(AppRoute.Agreement) },
                    )
                }
            }
        }
        page<AppRoute.Backup>(controller) {
            SettingsPage(controller, R.string.backup_title) { padding -> BackupPage(padding) }
        }
        page<AppRoute.Licenses>(controller) {
            SettingsPage(controller, R.string.open_source_licenses) { padding -> LicensesPage(padding) }
        }
        page<AppRoute.Contributors>(controller) {
            SettingsPage(controller, R.string.contributors_title) { padding -> ContributorsPage(padding) }
        }
        page<AppRoute.Agreement>(controller) {
            SettingsPage(controller, R.string.agreement_title) { padding -> AgreementPage(padding) }
        }
        page<AppRoute.Search>(controller) { route ->
            SearchScreen(
                initialQuery = route.query,
                onBack = { controller.pop() },
                onNavigate = { controller.pushUnique(it) },
            )
        }
        page<AppRoute.AlbumDetail>(controller) { route ->
            DetailScreen(
                albumId = route.albumId,
                onBack = { controller.pop() },
                onNavigate = { controller.pushUnique(it) },
            )
        }
        page<AppRoute.Reader>(controller) { route ->
            ReaderScreen(albumId = route.albumId, chapterId = route.chapterId, onBack = { controller.pop() })
        }
        page<AppRoute.Together>(controller) {
            val together = appContainer().together
            val openBook = rememberOpenRoomBook()
            TogetherScreen(
                onBack = { controller.pop() },
                onOpen = { book, spot ->
                    controller.pop()
                    val reading = (controller.backStack.lastOrNull() as? AppRoute.Reader)?.albumId == book.albumId
                    if (reading) spot?.let(together::jumpTo) else openBook(book, spot)
                },
            )
        }
        page<AppRoute.Favorites>(controller) {
            FavoritesScreen(onBack = { controller.pop() }, onNavigate = { controller.pushUnique(it) })
        }
        page<AppRoute.History>(controller) {
            HistoryScreen(onBack = { controller.pop() }, onNavigate = { controller.pushUnique(it) })
        }
        page<AppRoute.Lines>(controller) {
            LinesScreen(onBack = { controller.pop() })
        }
        page<AppRoute.Bookshelf>(controller) {
            BookshelfScreen(onNavigate = { controller.pushUnique(it) }, onBack = { controller.pop() })
        }
        page<AppRoute.ShelfGroups>(controller) {
            ShelfGroupsScreen(onBack = { controller.pop() })
        }
        page<AppRoute.Comments>(controller) { route ->
            CommentsScreen(albumId = route.albumId, title = route.title, compose = route.compose, onBack = { controller.pop() })
        }
        page<AppRoute.Register>(controller) {
            RegisterScreen(onBack = { controller.pop() })
        }
        page<AppRoute.TagFavorites>(controller) {
            TagFavoritesScreen(onBack = { controller.pop() }, onNavigate = { controller.pushUnique(it) })
        }
        page<AppRoute.Notifications>(controller) {
            NotificationsScreen(onBack = { controller.pop() }, onNavigate = { controller.pushUnique(it) })
        }
        page<AppRoute.DownloadSettings>(controller) {
            DownloadSettingsScreen(onBack = { controller.pop() })
        }
        page<AppRoute.Downloads>(controller) {
            DownloadsScreen(onBack = { controller.pop() }, onNavigate = { controller.pushUnique(it) })
        }
        page<AppRoute.DownloadAlbum>(controller) { route ->
            DownloadAlbumScreen(
                albumId = route.albumId,
                onBack = { controller.pop() },
                onNavigate = { controller.pushUnique(it) },
            )
        }
        val back: () -> Unit = { controller.pop() }
        val go: (AppRoute) -> Unit = { controller.pushUnique(it) }
        page<AppRoute.Ranking>(controller) { route -> RankingScreen(category = route.category, onBack = back, onNavigate = go) }
        page<AppRoute.Latest>(controller) { LatestScreen(onBack = back, onNavigate = go) }
        page<AppRoute.RandomPicks>(controller) { RandomScreen(onBack = back, onNavigate = go) }
        page<AppRoute.WeekPicks>(controller) { WeekScreen(onBack = back, onNavigate = go) }
        page<AppRoute.Serials>(controller) { SerialsScreen(onBack = back, onNavigate = go) }
        page<AppRoute.Featured>(controller) { FeaturedScreen(onBack = back, onNavigate = go) }
        page<AppRoute.Creators>(controller) { CreatorsScreen(onBack = back, onNavigate = go) }
        page<AppRoute.CreatorAuthor>(controller) { route -> CreatorAuthorScreen(route.authorId, route.name, onBack = back, onNavigate = go) }
        page<AppRoute.CreatorWork>(controller) { route -> CreatorWorkScreen(route.workId, route.title, onBack = back, onNavigate = go) }
        page<AppRoute.Novels>(controller) { NovelsScreen(onBack = back, onNavigate = go) }
        page<AppRoute.Novel>(controller) { route -> NovelScreen(route.novelId, onBack = back, onNavigate = go) }
        page<AppRoute.NovelReader>(controller) { route -> NovelReaderScreen(route.novelId, route.chapterId, onBack = back) }
        page<AppRoute.Articles>(controller) { ArticlesScreen(onBack = back, onNavigate = go) }
        page<AppRoute.Article>(controller) { route -> ArticleScreen(route.articleId, onBack = back, onNavigate = go) }
        page<AppRoute.Tracking>(controller) { TrackingScreen(onBack = back, onNavigate = go) }
        page<AppRoute.TagBlock>(controller) { TagBlockScreen(onBack = back) }
        page<AppRoute.Tasks>(controller) { TasksScreen(onBack = back) }
        page<AppRoute.CheckInHistory>(controller) { CheckInHistoryScreen(onBack = back) }
        page<AppRoute.Interests>(controller) { InterestsScreen(onBack = back, onNavigate = go) }
        page<AppRoute.ReadingStats>(controller) { ReadingStatsScreen(onBack = back, onNavigate = go) }
    }
}

@Composable
private fun SettingsPage(
    controller: NavController,
    titleRes: Int,
    snackbar: SnackbarHostState? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    ZeroPageFrame(
        title = stringResource(titleRes),
        onBack = { controller.pop() },
        bottomInset = 96.dp,
        snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize()) { content(readablePadding(padding, maxWidth)) }
    }
}
