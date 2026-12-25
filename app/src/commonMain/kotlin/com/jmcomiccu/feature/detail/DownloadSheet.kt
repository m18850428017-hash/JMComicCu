package com.jmcomiccu.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.core.vector
import com.jmcomiccu.data.download.AlbumDownload
import com.jmcomiccu.data.download.DownloadStatus
import com.kyant.shapes.RoundedRectangle
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.theme.ZeroTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Ok

private val TileHeight = 44.dp

/** Chapter picker for downloads; downloaded and queued chapters are marked and cannot be picked. */
@Composable
internal fun DownloadChaptersSheet(
    chapters: List<ComicChapter>,
    download: AlbumDownload?,
    onDismiss: () -> Unit,
    onConfirm: (List<ComicChapter>) -> Unit,
) {
    val taken = remember(download) {
        download?.chapters.orEmpty()
            .filter { it.status == DownloadStatus.Done || it.waiting }
            .associate { it.chapterId to it.status }
    }
    val available = chapters.filterNot { it.id in taken }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val allSelected = available.isNotEmpty() && selected.size == available.size

    ManagedBottomSheet(onDismiss = onDismiss, title = stringResource(R.string.download_pick_title)) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 72.dp),
            modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(chapters, key = { it.id }) { chapter ->
                val status = taken[chapter.id]
                PickTile(
                    chapter = chapter,
                    status = status,
                    selected = chapter.id in selected,
                    onClick = {
                        selected = if (chapter.id in selected) selected - chapter.id else selected + chapter.id
                    },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            TextButton(
                text = stringResource(if (allSelected) R.string.download_select_none else R.string.download_select_all),
                onClick = { selected = if (allSelected) emptyList() else available.map { it.id } },
                enabled = available.isNotEmpty(),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(R.string.download_confirm, selected.size),
                onClick = {
                    val picked = chapters.filter { it.id in selected }
                    close { onConfirm(picked) }
                },
                enabled = selected.isNotEmpty(),
                variant = ButtonVariant.Primary,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PickTile(chapter: ComicChapter, status: DownloadStatus?, selected: Boolean, onClick: () -> Unit) {
    val shape = remember { RoundedRectangle(14.dp) }
    val colors = ZeroTheme.colors
    Box(
        modifier = Modifier
            .height(TileHeight)
            .clip(shape)
            .background(if (selected) colors.accentContainer else colors.card)
            .clickable(enabled = status == null, onClick = onClick)
            .alpha(if (status == null) 1f else 0.55f)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.chapter_number, chapter.number),
            style = ZeroTheme.typography.label,
            color = if (selected) colors.onAccentContainer else colors.content,
            fontWeight = if (selected) FontWeight.SemiBold else null,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        if (status != null) {
            Icon(
                imageVector = if (status == DownloadStatus.Done) MiuixIcons.Symbol.Ok.vector() else MiuixIcons.Symbol.Download.vector(),
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp).size(12.dp),
            )
        }
    }
}
