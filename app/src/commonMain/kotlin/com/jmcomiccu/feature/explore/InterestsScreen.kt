package com.jmcomiccu.feature.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.R
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.jmcomiccu.data.feed.TasteRepository
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.LikeSelected

/** Learned interests of the local recommender. */
class InterestsViewModel(private val taste: TasteRepository) : MessageViewModel() {
    val state = taste.state

    fun tags(): List<Pair<String, Double>> = taste.interests(TagPrefix, MaxInterests)
    fun authors(): List<Pair<String, Double>> = taste.interests(AuthorPrefix, MaxInterests)
    fun forget(key: String) = taste.forget(key)
    fun unmute(key: String) = taste.unmute(key)
    fun reset() = taste.reset()

    companion object {
        const val TagPrefix = "t:"
        const val AuthorPrefix = "a:"
        private const val MaxInterests = 30
    }
}

/** Learned tags and authors with their strength, remove buttons and a reset action. */
@Composable
fun InterestsScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel { InterestsViewModel(taste) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var resetting by remember { mutableStateOf(false) }
    val tags = remember(state) { viewModel.tags() }
    val authors = remember(state) { viewModel.authors() }
    val search: (String) -> Unit = { onNavigate(AppRoute.Search(it)) }
    ZeroPageFrame(title = stringResource(R.string.interests_title), onBack = onBack) { padding ->
        LazyColumn(contentPadding = listPadding(padding)) {
            item(key = "summary") { SummaryCard(tags.size, authors.size) }
            interestGroup("tags", R.string.interests_tags, tags, InterestsViewModel.TagPrefix, viewModel::forget, search)
            interestGroup("authors", R.string.interests_authors, authors, InterestsViewModel.AuthorPrefix, viewModel::forget, search)
            mutedGroup(state.muted, viewModel::unmute)
            if (tags.isNotEmpty() || authors.isNotEmpty() || state.muted.isNotEmpty()) {
                item(key = "reset") {
                    Card(
                        modifier = Modifier.padding(horizontal = BlockEdge, vertical = 12.dp),
                        contentPadding = PaddingValues(vertical = 16.dp),
                        onClick = { resetting = true },
                    ) {
                        Text(
                            text = stringResource(R.string.interests_reset_all),
                            color = ZeroTheme.colors.danger,
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
    if (resetting) {
        ConfirmDialog(
            title = stringResource(R.string.interests_reset),
            message = stringResource(R.string.interests_reset_message),
            onDismiss = { resetting = false },
            onConfirm = {
                resetting = false
                viewModel.reset()
            },
        )
    }
}

@Composable
private fun SummaryCard(tagCount: Int, authorCount: Int) {
    val empty = tagCount == 0 && authorCount == 0
    Card(modifier = Modifier.padding(horizontal = BlockEdge, vertical = 6.dp), contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape).background(ZeroTheme.colors.accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.LikeSelected.vector(),
                    contentDescription = null,
                    tint = ZeroTheme.colors.accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.padding(start = 14.dp)) {
                Text(
                    text = if (empty) {
                        stringResource(R.string.interests_none_title)
                    } else {
                        stringResource(R.string.interests_summary, tagCount, authorCount)
                    },
                    color = ZeroTheme.colors.content,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.interests_hint),
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

private fun LazyListScope.interestGroup(
    key: String,
    titleRes: Int,
    entries: List<Pair<String, Double>>,
    prefix: String,
    onForget: (String) -> Unit,
    onOpen: (String) -> Unit,
) {
    if (entries.isEmpty()) return
    item(key = "$key-title") { SectionTitle(stringResource(titleRes)) }
    item(key = "$key-card") {
        var expanded by rememberSaveable(key) { mutableStateOf(false) }
        val strongest = entries.maxOf { it.second }.takeIf { it > 0.0 } ?: 1.0
        val shown = if (expanded) entries else entries.take(CollapsedCount)
        Card(modifier = Modifier.padding(horizontal = BlockEdge, vertical = 6.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            shown.forEach { (name, weight) ->
                InterestRow(
                    name = name,
                    strength = (weight / strongest).toFloat(),
                    onOpen = { onOpen(name) },
                    onForget = { onForget(prefix + name) },
                )
            }
            if (entries.size > CollapsedCount) {
                Text(
                    text = if (expanded) {
                        stringResource(R.string.interests_collapse)
                    } else {
                        stringResource(R.string.interests_show_all, entries.size)
                    },
                    color = ZeroTheme.colors.accent,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .padding(vertical = 12.dp),
                )
            }
        }
    }
}

/** Blocked authors and tags with an unblock button each. */
private fun LazyListScope.mutedGroup(keys: List<String>, onUnmute: (String) -> Unit) {
    if (keys.isEmpty()) return
    item(key = "muted-title") { SectionTitle(stringResource(R.string.interests_muted)) }
    item(key = "muted-card") {
        Card(modifier = Modifier.padding(horizontal = BlockEdge, vertical = 6.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            keys.asReversed().forEach { key ->
                val name = key.substringAfter(':')
                val label = if (key.startsWith(InterestsViewModel.AuthorPrefix)) {
                    stringResource(R.string.interests_muted_author, name)
                } else {
                    stringResource(R.string.interests_muted_tag, name)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        color = ZeroTheme.colors.content,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier.padding(start = 8.dp).size(36.dp).clip(CircleShape).clickable { onUnmute(key) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Close1.vector(),
                            contentDescription = stringResource(R.string.interests_unmute),
                            tint = ZeroTheme.colors.contentMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Name with a bar of its strength relative to the strongest entry, and a remove button. */
@Composable
private fun InterestRow(name: String, strength: Float, onOpen: () -> Unit, onForget: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = name,
                color = ZeroTheme.colors.content,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(BarShape)
                    .background(ZeroTheme.colors.content.copy(alpha = 0.07f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(strength.coerceIn(MinBar, 1f))
                        .height(4.dp)
                        .clip(BarShape)
                        .background(ZeroTheme.colors.accent.copy(alpha = 0.35f + 0.65f * strength.coerceIn(0f, 1f))),
                )
            }
        }
        Box(
            modifier = Modifier.padding(start = 8.dp).size(36.dp).clip(CircleShape).clickable(onClick = onForget),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.Close1.vector(),
                contentDescription = stringResource(R.string.interests_forget),
                tint = ZeroTheme.colors.contentMuted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private val BarShape = RoundedCornerShape(2.dp)
private const val MinBar = 0.06f
private const val CollapsedCount = 8
