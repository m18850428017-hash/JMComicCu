package com.jmcomiccu.feature.home

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.jmcomiccu.R
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.jmcomiccu.feature.main.MainTab
import com.jmcomiccu.feature.main.ScrollToTopEffect
import com.jmcomiccu.feature.settings.homeTitleText
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.Scaffold
import com.zeroui.kit.components.TopAppBar
import com.zeroui.kit.components.rememberTopBarScrollBehavior
import com.zeroui.kit.glass.BlurredTopBar
import com.zeroui.kit.glass.LocalPageBackground
import com.zeroui.kit.glass.rememberTopBarBackdrop
import com.zeroui.kit.glass.topBarBlurSource
import com.zeroui.kit.glass.topBarColor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Home tab: recommended albums four per screen, with search and settings in the top bar; tapping the bar or the Home tab again returns to the first screen. */
@Composable
fun HomeScreen(
    bottomPadding: Dp,
    hasUpdate: Boolean,
    onUpdateClick: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
) {
    val viewModel = appViewModel { FeedViewModel(feed, taste, history) }
    val homeBackground = LocalPageBackground.current ?: rememberPageBackground()

    CompositionLocalProvider(LocalPageBackground provides homeBackground) {
        val scrollBehavior = rememberTopBarScrollBehavior()
        val topBarBackdrop = rememberTopBarBackdrop()
        var scrollToTop by remember { mutableIntStateOf(0) }
        ScrollToTopEffect(MainTab.Home) { scrollToTop++ }
        Scaffold(
            topBar = {
                BlurredTopBar(topBarBackdrop, scrollBehavior) {
                    TopAppBar(
                        modifier = Modifier.pointerInput(Unit) { detectTapGestures(onTap = { scrollToTop++ }) },
                        color = topBarColor(topBarBackdrop),
                        title = homeTitleText(stringResource(R.string.app_name)),
                        largeTitle = stringResource(R.string.home_large_title),
                        scrollBehavior = scrollBehavior,
                        backdrop = topBarBackdrop,
                        actions = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (hasUpdate) {
                                    IconButton(onClick = onUpdateClick) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_alert_circle),
                                            contentDescription = stringResource(R.string.update_available),
                                            tint = MiuixTheme.colorScheme.error,
                                        )
                                    }
                                }
                                IconButton(onClick = { onNavigate(AppRoute.Search()) }) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Search.vector(),
                                        contentDescription = stringResource(R.string.search),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                                IconButton(onClick = { onNavigate(AppRoute.AppSettings) }) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Settings.vector(),
                                        contentDescription = stringResource(R.string.app_settings),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        },
                    )
                }
            },
        ) { innerPadding ->
            Box(Modifier.fillMaxSize().topBarBlurSource(topBarBackdrop)) {
                HomeFeed(
                    viewModel = viewModel,
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = innerPadding.calculateBottomPadding() + bottomPadding,
                    ),
                    topBarScroll = scrollBehavior,
                    onNavigate = onNavigate,
                    scrollToTopRequests = scrollToTop,
                )
            }
        }
    }
}
