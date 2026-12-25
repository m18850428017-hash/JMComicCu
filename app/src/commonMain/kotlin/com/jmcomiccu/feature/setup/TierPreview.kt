package com.jmcomiccu.feature.setup

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmcomiccu.R
import com.jmcomiccu.feature.main.CapsuleBarGap
import com.jmcomiccu.feature.main.CapsuleBarHeight
import com.jmcomiccu.feature.main.CapsuleTabBar
import com.jmcomiccu.feature.main.MainTab
import com.jmcomiccu.feature.main.mainTabIcon
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.NavBarItem
import com.zeroui.kit.components.Scaffold
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TopAppBar
import com.zeroui.kit.glass.BlurredTopBar
import com.zeroui.kit.glass.HyperNavigationBar
import com.zeroui.kit.glass.LiquidBottomTab
import com.zeroui.kit.glass.LiquidBottomTabs
import com.zeroui.kit.glass.LocalLiquidBottomTabActive
import com.zeroui.kit.glass.LocalLiquidIntensity
import com.zeroui.kit.glass.blurSource
import com.zeroui.kit.glass.isHyperGlass
import com.zeroui.kit.glass.liquidSource
import com.zeroui.kit.glass.rememberBlurBackdrop
import com.zeroui.kit.glass.rememberLiquidBackdrop
import com.zeroui.kit.glass.rememberTopBarBackdrop
import com.zeroui.kit.glass.topBarBlurSource
import com.zeroui.kit.glass.topBarColor
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.theme.LocalTopBarStyle
import com.zeroui.kit.theme.TopBarStyle
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.delay

/**
 * Miniature home page drawn with the real top bar and tab bar of the current appearance:
 * the feed scrolls a little and the tab bar steps through its tabs in a loop.
 */
@Composable
internal fun TierPreview(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(FrameRadius)
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .width(ScreenWidth * PreviewScale)
                .aspectRatio(ScreenWidth / ScreenHeight)
                .clip(shape)
                .border(4.dp, ZeroTheme.colors.content.copy(alpha = 0.85f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .requiredSize(ScreenWidth, ScreenHeight)
                    .graphicsLayer {
                        scaleX = PreviewScale
                        scaleY = PreviewScale
                    }
                    .consumeWindowInsets(WindowInsets.safeDrawing),
            ) {
                PreviewScreen()
            }
            Box(Modifier.matchParentSize().pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } })
        }
    }
}

@Composable
private fun PreviewScreen() {
    val liquidBackdrop = rememberLiquidBackdrop()
    val liquid = liquidBackdrop != null
    val navBackdrop = if (liquid) null else rememberBlurBackdrop()
    val topBackdrop = rememberTopBarBackdrop()
    val hyper = isHyperGlass()
    val tabs = MainTab.entries
    val scroll = rememberScrollState()
    var selected by remember { mutableIntStateOf(0) }
    val position = remember { Animatable(0f) }
    val reduced = LocalReducedMotion.current
    val travel = with(LocalDensity.current) { FeedTravel.roundToPx() }
    LaunchedEffect(reduced, travel) {
        if (reduced) return@LaunchedEffect
        while (true) {
            delay(StepMillis)
            scroll.animateScrollTo(travel, tween(ScrollMillis, easing = FastOutSlowInEasing))
            for (tab in 1..tabs.lastIndex) {
                delay(StepMillis)
                selected = tab
            }
            delay(StepMillis)
            selected = 0
            scroll.animateScrollTo(0, tween(ScrollMillis, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(selected) { position.animateTo(selected.toFloat(), spring(dampingRatio = 0.8f, stiffness = 380f)) }
    Box(Modifier.fillMaxSize().background(ZeroTheme.colors.page)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (navBackdrop != null) Modifier.blurSource(navBackdrop) else Modifier)
                .liquidSource(liquidBackdrop),
        ) {
            Scaffold(
                contentWindowInsets = WindowInsets(0),
                topBar = {
                    CompositionLocalProvider(LocalTopBarStyle provides TopBarStyle.Compact) {
                        BlurredTopBar(topBackdrop, null) {
                            TopAppBar(
                                title = stringResource(R.string.app_name),
                                color = topBarColor(topBackdrop),
                                backdrop = topBackdrop,
                            )
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().topBarBlurSource(topBackdrop)) {
                    PreviewFeed(scroll, PaddingValues(top = padding.calculateTopPadding(), bottom = 140.dp))
                }
            }
        }
        Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            when {
                liquidBackdrop != null -> Box(Modifier.fillMaxWidth().padding(bottom = 28.dp), contentAlignment = Alignment.Center) {
                    val iconColor = ZeroTheme.colors.content
                    LiquidBottomTabs(
                        selectedTabIndex = { selected },
                        onTabSelected = {},
                        backdrop = liquidBackdrop,
                        tabsCount = tabs.size,
                        modifier = Modifier.width(ScreenWidth * 0.74f),
                        barHeight = CapsuleBarHeight,
                        intensity = LocalLiquidIntensity.current,
                    ) {
                        tabs.forEach { tab ->
                            LiquidBottomTab(onClick = {}) {
                                val tint = if (LocalLiquidBottomTabActive.current) iconColor else iconColor.copy(alpha = 0.4f)
                                Icon(imageVector = mainTabIcon(tab), contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                                Text(text = stringResource(tab.labelRes), color = tint, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                            }
                        }
                    }
                }
                hyper -> HyperNavigationBar(
                    items = tabs.map { NavBarItem(stringResource(it.labelRes), mainTabIcon(it)) },
                    selectedIndex = selected,
                    onSelect = {},
                    backdrop = navBackdrop,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = CapsuleBarGap),
                )
                else -> CapsuleTabBar(
                    tabs = tabs,
                    selected = tabs[selected],
                    position = { position.value },
                    onSelect = {},
                    showsDot = { false },
                    showLabels = true,
                    backdrop = navBackdrop,
                )
            }
        }
    }
}

/** Two columns of gray placeholder covers, scrolled by [scroll] only. */
@Composable
private fun PreviewFeed(scroll: ScrollState, padding: PaddingValues) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll, enabled = false)
            .padding(padding)
            .padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(CoverRows) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(2) { column ->
                    PreviewCover(index = row * 2 + column, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Placeholder cover: a gray block with a round mark and two title lines. */
@Composable
private fun PreviewCover(index: Int, modifier: Modifier) {
    val content = ZeroTheme.colors.content
    val shade = CoverShades[index % CoverShades.size]
    Box(
        modifier = modifier
            .height(220.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(content.copy(alpha = shade), content.copy(alpha = shade + 0.06f)))),
    ) {
        Box(
            Modifier
                .align(Alignment.Center)
                .size(64.dp)
                .clip(RoundedCornerShape(50))
                .background(content.copy(alpha = 0.08f)),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.fillMaxWidth(0.8f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(content.copy(alpha = 0.16f)))
            Box(Modifier.fillMaxWidth(0.5f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(content.copy(alpha = 0.1f)))
        }
    }
}

private val ScreenWidth = 360.dp
private val ScreenHeight = 640.dp
private const val PreviewScale = 0.52f
private val FrameRadius = 22.dp
private const val CoverRows = 4
private val FeedTravel = 260.dp
private const val ScrollMillis = 1_200
private const val StepMillis = 900L
private val CoverShades = listOf(0.1f, 0.16f, 0.13f, 0.08f, 0.18f, 0.11f)
