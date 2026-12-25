@file:OptIn(ExperimentalComposeUiApi::class)
package com.jmcomiccu.feature.main

import androidx.compose.ui.ExperimentalComposeUiApi

import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime

import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.zeroui.kit.components.Text
import com.zeroui.kit.glass.LiquidRailTab
import com.zeroui.kit.glass.LiquidRailTabs
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.jmcomiccu.platform.AppEnvironment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.NavBarItem
import com.zeroui.kit.glass.HyperNavigationBar
import com.zeroui.kit.glass.HyperNavigationRail
import com.zeroui.kit.glass.HyperNavigationRailWidth
import com.zeroui.kit.glass.LiquidBottomTab
import com.zeroui.kit.glass.LiquidBottomTabs
import com.zeroui.kit.glass.LocalLiquidBottomTabActive
import com.zeroui.kit.glass.LocalLiquidIntensity
import com.zeroui.kit.glass.LocalPageBackground
import com.zeroui.kit.glass.isHyperGlass
import com.zeroui.kit.glass.isLiquidGlassSupported
import com.zeroui.kit.glass.liquidSource
import com.zeroui.kit.glass.rememberBlurBackdrop
import com.zeroui.kit.glass.rememberLiquidBackdrop
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.LocalGlassMode
import com.zeroui.kit.theme.isMaterial
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.BuildConfig
import com.jmcomiccu.R
import com.jmcomiccu.data.AvailableUpdate
import com.jmcomiccu.data.UpdateResult
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.category.CategoryScreen
import com.jmcomiccu.feature.home.HomeScreen
import com.jmcomiccu.feature.home.rememberPageBackground
import com.jmcomiccu.feature.settings.BackgroundScope
import com.jmcomiccu.feature.settings.LocalAppController
import com.jmcomiccu.feature.settings.LocalAppearanceExtras
import com.jmcomiccu.feature.settings.NavLabelMode
import com.jmcomiccu.feature.settings.observe
import com.jmcomiccu.feature.settings.WideNav
import com.jmcomiccu.feature.mine.MineScreen
import com.jmcomiccu.feature.shelf.BookshelfScreen
import com.jmcomiccu.feature.update.UpdateDialog
import com.jmcomiccu.feature.update.releaseChecker
import com.jmcomiccu.feature.widget.ShelfWidget
import com.jmcomiccu.navigation.AppRoute
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.transition.NavTransitionScope
import com.zeroui.kit.glass.blurSource
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import androidx.compose.material3.Badge as MaterialBadge
import androidx.compose.material3.BadgedBox as MaterialBadgedBox
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.MaterialTheme as Material
import androidx.compose.material3.NavigationBar as MaterialNavigationBar
import androidx.compose.material3.NavigationBarItem as MaterialNavigationBarItem
import androidx.compose.material3.NavigationRail as MaterialNavigationRail
import androidx.compose.material3.NavigationRailItem as MaterialNavigationRailItem
import androidx.compose.material3.Text as MaterialText

private val NavBottomPadding = 96.dp
private val UpdateDot: @Composable () -> Unit = { Badge() }
private val MaterialNavBottomPadding = 80.dp
private val RailMinWidth = 600.dp
private val NavGlassMaxWidth = 380.dp
private val NavGlassTabWidth = 96.dp
private const val NavGlassWidthFraction = 0.74f
private val LiquidNavBottomGap = 28.dp
private val LiquidRailWidth = 64.dp
private val LiquidRailLabeledTabHeight = 72.dp
private val HyperNavHorizontalPadding = 24.dp
private const val AutoCheckIntervalMs = 6 * 60 * 60 * 1000L
private const val NavRetreatSpan = 0.6f

/** Navigation bar placement, used to pick the retreat direction. */
private enum class NavEdge { Bottom, Start }

/**
 * Moves a navigation bar off its edge and fades it as this page gets covered.
 *
 * @param extraDistance Gap between the bar and the screen edge, added to the travel distance.
 */
private fun Modifier.retreatWhenCovered(
    transition: NavTransitionScope,
    edge: NavEdge,
    reduced: Boolean,
    extraDistance: Dp = 0.dp,
): Modifier = graphicsLayer {
    val covered = (transition.relativeDepth / NavRetreatSpan).coerceIn(0f, 1f)
    val eased = covered * covered * (3f - 2f * covered)
    alpha = 1f - eased
    if (!reduced) {
        when (edge) {
            NavEdge.Bottom -> translationY = eased * (size.height + extraDistance.toPx())
            NavEdge.Start -> {
                val direction = if (transition.layoutDirection == LayoutDirection.Rtl) 1f else -1f
                translationX = direction * eased * size.width
            }
        }
    }
}

/**
 * Main frame: tab pager with a capsule bar, HyperOS bar, Liquid Glass bar or side rail.
 *
 * @param isActive True while this page is the top of the navigation stack.
 */
@Composable
fun MainScreen(
    isActive: Boolean,
    onNavigate: (AppRoute) -> Unit,
) {
    val controller = LocalAppController.current
    val visibleTabs = controller.observe { it.navLayout().order }
    val pagerState = rememberPagerState(
        initialPage = visibleTabs.indexOf(MainTab.Home).coerceAtLeast(0),
        pageCount = { visibleTabs.size },
    )
    val pagerScope = rememberCoroutineScope()
    val tab = visibleTabs.getOrElse(pagerState.targetPage) { MainTab.Home }

    var activeTab by rememberSaveable { mutableStateOf(MainTab.Home) }
    val visibleTabsState = rememberUpdatedState(visibleTabs)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            visibleTabsState.value.getOrNull(page)?.let { activeTab = it }
        }
    }
    LaunchedEffect(visibleTabs) {
        val index = visibleTabs.indexOf(activeTab).let { if (it >= 0) it else 0 }
        if (index != pagerState.currentPage) pagerState.scrollToPage(index)
    }
    var neighborsReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        neighborsReady = true
    }
    val goToTab: (Int) -> Unit = { index ->
        if (index != pagerState.targetPage) {
            pagerScope.launch { pagerState.springAnimateToPage(index) }
        } else {
            visibleTabs.getOrNull(index)?.let(TabScrollRequests::request)
        }
    }

    var showExit by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AvailableUpdate?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val settings = controller.settings
        if (!settings.autoCheckUpdate) return@LaunchedEffect
        val now = platformCurrentTimeMillis()
        if (now - settings.lastUpdateCheck < AutoCheckIntervalMs) return@LaunchedEffect
        when (val result = releaseChecker().check(BuildConfig.VERSION_NAME)) {
            is UpdateResult.Available -> {
                val skipped = result.update.versionName == settings.skippedUpdate
                availableUpdate = result.update.takeUnless { skipped }
                showUpdateDialog = !skipped
                controller.setLastUpdateCheck(now)
            }
            UpdateResult.UpToDate -> {
                availableUpdate = null
                controller.setLastUpdateCheck(now)
            }
            UpdateResult.Failed -> Unit
        }
    }

    val glassMode = LocalGlassMode.current
    val liquid = glassMode == GlassMode.Liquid && isLiquidGlassSupported()
    val hyper = isHyperGlass()
    val backdrop = if (liquid) null else rememberBlurBackdrop()
    val liquidBackdrop = rememberLiquidBackdrop()
    val intensity = LocalLiquidIntensity.current
    val selectedTabProvider = remember(pagerState) { { pagerState.targetPage } }

    BackHandler(enabled = isActive) {
        if (tab != MainTab.Home) goToTab(visibleTabs.indexOf(MainTab.Home)) else showExit = true
    }

    val material = isMaterial()
    val background = if (material) Material.colorScheme.surfaceContainer else MiuixTheme.colorScheme.background

    val tabs: @Composable (bottomPadding: Dp) -> Unit = { padding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = if (neighborsReady) 1 else 0,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                snapAnimationSpec = PagerNavigationSpringSpec,
            ),
            key = { visibleTabs.getOrNull(it)?.name ?: "page-$it" },
        ) { index ->
            when (visibleTabs.getOrNull(index)) {
                MainTab.Home -> HomeScreen(
                    bottomPadding = padding,
                    hasUpdate = availableUpdate != null,
                    onUpdateClick = { if (availableUpdate != null) showUpdateDialog = true },
                    onNavigate = onNavigate,
                )
                MainTab.Discover -> CategoryScreen(bottomPadding = padding, onNavigate = onNavigate)
                MainTab.Shelf -> BookshelfScreen(onNavigate = onNavigate, bottomPadding = padding)
                MainTab.Mine -> MineScreen(bottomPadding = padding, onNavigate = onNavigate)
                null -> Unit
            }
        }
    }

    val openRequest by LaunchRequests.open.collectAsStateWithLifecycle()
    LaunchedEffect(openRequest) {
        if (openRequest != ShelfWidget.OpenShelf) return@LaunchedEffect
        val index = visibleTabs.indexOf(MainTab.Shelf)
        if (index >= 0 && isActive) pagerState.scrollToPage(index) else onNavigate(AppRoute.Bookshelf)
        LaunchRequests.consume()
    }
    val shelfUpdates by appContainer().bookshelf.shelf.collectAsStateWithLifecycle()
    val showsDot: (MainTab) -> Boolean = { entry ->
        (entry == MainTab.Home && availableUpdate != null) || (entry == MainTab.Shelf && shelfUpdates.updateCount > 0)
    }
    val tabBadge: (MainTab) -> (@Composable () -> Unit)? = { entry ->
        if (showsDot(entry)) UpdateDot else null
    }
    val navLabels = LocalAppearanceExtras.current.navLabels
    val railAllowed = LocalAppearanceExtras.current.wideNav == WideNav.Rail

    val capsuleBar: @Composable () -> Unit = {
        CapsuleTabBar(
            tabs = visibleTabs,
            selected = tab,
            position = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
            onSelect = goToTab,
            showsDot = showsDot,
            showLabels = navLabels != NavLabelMode.IconOnly,
            backdrop = backdrop,
        )
    }
    val navItems = visibleTabs.map { NavBarItem(stringResource(it.labelRes), mainTabIcon(it)) }
    val navBadge: (Int) -> (@Composable () -> Unit)? = { index -> visibleTabs.getOrNull(index)?.let(tabBadge) }
    val hyperBar: @Composable () -> Unit = {
        HyperNavigationBar(
            items = navItems,
            selectedIndex = visibleTabs.indexOf(tab),
            onSelect = goToTab,
            backdrop = backdrop,
            modifier = Modifier.fillMaxWidth().padding(horizontal = HyperNavHorizontalPadding),
            showLabels = navLabels != NavLabelMode.IconOnly,
            badge = navBadge,
        )
    }
    val hyperRail: @Composable () -> Unit = {
        HyperNavigationRail(
            items = navItems,
            selectedIndex = visibleTabs.indexOf(tab),
            onSelect = goToTab,
            backdrop = backdrop,
            badge = navBadge,
        )
    }
    val capsuleRail: @Composable () -> Unit = {
        CapsuleTabRail(
            tabs = visibleTabs,
            selected = tab,
            position = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
            onSelect = goToTab,
            showsDot = showsDot,
            showLabels = navLabels != NavLabelMode.IconOnly,
            backdrop = backdrop,
        )
    }
    val liquidIconColor = MiuixTheme.colorScheme.onSurfaceContainer
    val liquidTabContent: @Composable (MainTab) -> Unit = { entry ->
        val active = LocalLiquidBottomTabActive.current
        val tint = if (active) liquidIconColor else liquidIconColor.copy(alpha = 0.4f)
        val label = stringResource(entry.labelRes)
        val showLabel = navLabels == NavLabelMode.IconAndText || (navLabels == NavLabelMode.SelectedOnly && entry == tab)
        Icon(
            imageVector = mainTabIcon(entry),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(if (showLabel) 24.dp else 27.dp),
        )
        if (showLabel) {
            Text(
                text = label,
                color = tint,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
    val materialIcon: @Composable (MainTab) -> Unit = { entry ->
        MaterialBadgedBox(
            badge = { if (showsDot(entry)) MaterialBadge() },
        ) {
            MaterialIcon(imageVector = mainTabIcon(entry), contentDescription = null)
        }
    }
    val materialBar: @Composable () -> Unit = {
        MaterialNavigationBar {
            visibleTabs.forEach { entry ->
                MaterialNavigationBarItem(
                    selected = tab == entry,
                    onClick = { goToTab(visibleTabs.indexOf(entry)) },
                    icon = { materialIcon(entry) },
                    label = if (navLabels == NavLabelMode.IconOnly) {
                        null
                    } else {
                        { MaterialText(stringResource(entry.labelRes)) }
                    },
                    alwaysShowLabel = navLabels == NavLabelMode.IconAndText,
                )
            }
        }
    }
    val materialRail: @Composable () -> Unit = {
        MaterialNavigationRail {
            visibleTabs.forEach { entry ->
                MaterialNavigationRailItem(
                    selected = tab == entry,
                    onClick = { goToTab(visibleTabs.indexOf(entry)) },
                    icon = { materialIcon(entry) },
                    label = if (navLabels == NavLabelMode.IconOnly) {
                        null
                    } else {
                        { MaterialText(stringResource(entry.labelRes)) }
                    },
                    alwaysShowLabel = navLabels == NavLabelMode.IconAndText,
                )
            }
        }
    }

    val navTransition = LocalNavTransitionScope.current
    val reducedMotion = LocalReducedMotion.current
    val bottomRetreat = Modifier.retreatWhenCovered(navTransition, NavEdge.Bottom, reducedMotion)

    val pageBackground = rememberPageBackground()
        ?.takeIf { LocalAppearanceExtras.current.bgScope == BackgroundScope.All }
    CompositionLocalProvider(LocalPageBackground provides pageBackground) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(background)) {
            val liquidWidth = minOf(maxWidth * NavGlassWidthFraction, NavGlassMaxWidth, NavGlassTabWidth * visibleTabs.size)
            when {
                maxWidth >= RailMinWidth && railAllowed && hyper -> Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (backdrop != null) Modifier.blurSource(backdrop) else Modifier)
                            .padding(start = HyperNavigationRailWidth),
                    ) {
                        tabs(0.dp)
                    }
                    Box(modifier = Modifier.retreatWhenCovered(navTransition, NavEdge.Start, reducedMotion)) {
                        hyperRail()
                    }
                }
                maxWidth >= RailMinWidth && railAllowed && material -> Row(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.retreatWhenCovered(navTransition, NavEdge.Start, reducedMotion)) { materialRail() }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) { tabs(0.dp) }
                }
                liquid && liquidBackdrop != null && maxWidth >= RailMinWidth && railAllowed -> Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .liquidSource(liquidBackdrop)
                            .padding(start = LiquidRailWidth + CapsuleRailGap * 2),
                    ) {
                        tabs(0.dp)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
                            .padding(start = CapsuleRailGap)
                            .retreatWhenCovered(navTransition, NavEdge.Start, reducedMotion),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        val tabHeight = if (navLabels == NavLabelMode.IconOnly) LiquidRailWidth else LiquidRailLabeledTabHeight
                        LiquidRailTabs(
                            selectedTabIndex = selectedTabProvider,
                            onTabSelected = goToTab,
                            backdrop = liquidBackdrop,
                            tabsCount = visibleTabs.size,
                            modifier = Modifier.height(tabHeight * visibleTabs.size + 8.dp),
                            railWidth = LiquidRailWidth,
                            intensity = intensity,
                        ) {
                            visibleTabs.forEach { entry ->
                                LiquidRailTab(onClick = { goToTab(visibleTabs.indexOf(entry)) }) {
                                    liquidTabContent(entry)
                                }
                            }
                        }
                    }
                }
                maxWidth >= RailMinWidth && railAllowed -> Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (backdrop != null) Modifier.blurSource(backdrop) else Modifier),
                    ) {
                        Box(modifier = Modifier.fillMaxSize().padding(start = CapsuleRailContentPadding)) { tabs(0.dp) }
                    }
                    Box(modifier = Modifier.retreatWhenCovered(navTransition, NavEdge.Start, reducedMotion)) { capsuleRail() }
                }
                material -> Box(modifier = Modifier.fillMaxSize()) {
                    tabs(MaterialNavBottomPadding)
                    Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(bottomRetreat)) {
                        materialBar()
                    }
                }
                liquid && liquidBackdrop != null -> Box(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxSize().liquidSource(liquidBackdrop)) { tabs(CapsuleBarHeight + LiquidNavBottomGap + 16.dp) }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = LiquidNavBottomGap)
                            .retreatWhenCovered(navTransition, NavEdge.Bottom, reducedMotion, LiquidNavBottomGap),
                    ) {
                        LiquidBottomTabs(
                            selectedTabIndex = selectedTabProvider,
                            onTabSelected = goToTab,
                            backdrop = liquidBackdrop,
                            tabsCount = visibleTabs.size,
                            modifier = Modifier.width(liquidWidth),
                            barHeight = CapsuleBarHeight,
                            intensity = intensity,
                        ) {
                            visibleTabs.forEach { entry ->
                                LiquidBottomTab(onClick = { goToTab(visibleTabs.indexOf(entry)) }) {
                                    liquidTabContent(entry)
                                }
                            }
                        }
                    }
                }
                else -> Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (backdrop != null) Modifier.blurSource(backdrop) else Modifier),
                    ) {
                        tabs(if (hyper) NavBottomPadding else CapsuleContentPadding)
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .retreatWhenCovered(navTransition, NavEdge.Bottom, reducedMotion, CapsuleBarGap),
                    ) {
                        if (hyper) hyperBar() else capsuleBar()
                    }
                }
            }
        }
    }

    if (showExit) {
        ConfirmDialog(
            title = stringResource(R.string.exit_app),
            message = stringResource(R.string.exit_app_msg),
            confirmText = stringResource(R.string.exit),
            onDismiss = { showExit = false },
            onConfirm = {
                showExit = false
                AppEnvironment.exitApp()
            },
        )
    }

    UpdateDialog(
        update = if (showUpdateDialog) availableUpdate else null,
        onDismiss = { showUpdateDialog = false },
        onSkip = { version ->
            controller.setSkippedUpdate(version)
            availableUpdate = null
            showUpdateDialog = false
        },
    )
}
