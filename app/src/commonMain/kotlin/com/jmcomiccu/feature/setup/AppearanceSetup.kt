package com.jmcomiccu.feature.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmcomiccu.R
import com.jmcomiccu.feature.settings.LocalAppController
import com.jmcomiccu.feature.settings.PerformanceTier
import com.jmcomiccu.feature.settings.readDeviceProfile
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.NavBarItem
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.glass.HyperNavigationBar
import com.zeroui.kit.theme.ZeroTheme

/**
 * First-launch appearance setup shown after the agreement: one of three performance tiers, with the
 * tier that fits this phone suggested. Each choice takes effect at once; [onDone] ends the setup.
 */
@Composable
fun AppearanceSetup(onDone: () -> Unit) {
    val controller = LocalAppController.current
    val context = LocalContext.current
    val device = remember { readDeviceProfile(context) }
    val suggested = device.suggestedTier
    var tier by rememberSaveable { mutableStateOf(suggested) }
    LaunchedEffect(Unit) { controller.applyPerformanceTier(tier) }
    val pick: (PerformanceTier) -> Unit = { picked ->
        tier = picked
        controller.applyPerformanceTier(picked)
    }

    ZeroPageFrame(title = stringResource(R.string.setup_title)) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item(key = "intro") { IntroBox(suggested) }
            item(key = "preview") { TierPreview(Modifier.padding(top = 12.dp, bottom = 6.dp)) }
            item(key = "tier-title") { SectionTitle(stringResource(R.string.setup_tier)) }
            item(key = "tiers") {
                val tiers = PerformanceTier.entries
                val items = tiers.map { NavBarItem(stringResource(it.titleRes), levelIcon(it.ordinal + 1)) }
                HyperNavigationBar(
                    items = items,
                    selectedIndex = tiers.indexOf(tier),
                    onSelect = { pick(tiers[it]) },
                    backdrop = null,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    badge = { index -> if (tiers[index] == suggested) ({ SuggestedBadge() }) else null },
                    floatingInsets = false,
                )
            }
            item(key = "tags") {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    tier.tagsRes.forEach { res -> TierTag(stringResource(res)) }
                }
            }
            item(key = "done") {
                TextButton(
                    text = stringResource(R.string.setup_done),
                    onClick = {
                        controller.applyPerformanceTier(tier)
                        onDone()
                    },
                    variant = ButtonVariant.Primary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
                )
            }
        }
    }
}

/** Light accent box with the page description, where more theme options live, and the suggested tier. */
@Composable
private fun IntroBox(suggested: PerformanceTier) {
    val colors = ZeroTheme.colors
    Column(
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.accent.copy(alpha = 0.1f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.setup_intro),
            style = ZeroTheme.typography.label,
            color = colors.content,
        )
        Text(
            text = stringResource(R.string.setup_more_themes),
            style = ZeroTheme.typography.caption,
            color = colors.contentMuted,
        )
        Text(
            text = stringResource(R.string.setup_suggested, stringResource(suggested.titleRes)),
            style = ZeroTheme.typography.label,
            fontWeight = FontWeight.SemiBold,
            color = colors.accent,
        )
    }
}

/** Small accent mark on the suggested tier. */
@Composable
private fun SuggestedBadge() {
    val colors = ZeroTheme.colors
    Text(
        text = stringResource(R.string.setup_recommended),
        fontSize = 9.sp,
        fontWeight = FontWeight.SemiBold,
        color = colors.onAccent,
        maxLines = 1,
        modifier = Modifier
            .clip(TagShape)
            .background(colors.accent)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** Feature tag of a tier: accent text on a light accent pill. */
@Composable
private fun TierTag(text: String) {
    val accent = ZeroTheme.colors.accent
    Text(
        text = text,
        style = ZeroTheme.typography.caption,
        fontWeight = FontWeight.Medium,
        color = accent,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .clip(TagShape)
            .background(accent.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Three rising signal bars with the first [level] solid and the rest faint. */
private fun levelIcon(level: Int): ImageVector = LevelIcons.getOrPut(level) {
    ImageVector.Builder(name = "level$level", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply {
            repeat(3) { index ->
                val left = 3f + index * 6.5f
                val top = 18f - (index + 1) * 4.5f
                addPath(
                    pathData = PathBuilder().apply {
                        moveTo(left + 1.2f, top)
                        horizontalLineTo(left + 3.8f)
                        arcTo(1.2f, 1.2f, 0f, false, true, left + 5f, top + 1.2f)
                        verticalLineTo(20f)
                        horizontalLineTo(left)
                        verticalLineTo(top + 1.2f)
                        arcTo(1.2f, 1.2f, 0f, false, true, left + 1.2f, top)
                        close()
                    }.nodes,
                    fill = SolidColor(Color.Black),
                    fillAlpha = if (index < level) 1f else 0.25f,
                )
            }
        }
        .build()
}

private val LevelIcons = HashMap<Int, ImageVector>()

private val CardRadius = 18.dp
private val CardShape = RoundedCornerShape(CardRadius)
private val TagShape = RoundedCornerShape(50)
