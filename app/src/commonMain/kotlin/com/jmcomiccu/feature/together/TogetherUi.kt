package com.jmcomiccu.feature.together

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.data.together.ReadingSpot
import com.jmcomiccu.data.together.RoomBook
import com.jmcomiccu.data.together.RoomEnd
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.comic.chapterLabel
import com.jmcomiccu.navigation.AppRoute
import com.jmcomiccu.navigation.LocalNavigate
import com.zeroui.kit.components.Text
import com.zeroui.kit.theme.ZeroTheme

internal val NoteShape = RoundedCornerShape(18.dp)
private val PillShape = RoundedCornerShape(50)

/** Text on a light accent background; [danger] uses the danger color. */
@Composable
internal fun NoteBox(text: String, modifier: Modifier = Modifier, danger: Boolean = false) {
    val tint = if (danger) ZeroTheme.colors.danger else ZeroTheme.colors.accent
    Text(
        text = text,
        style = ZeroTheme.typography.label,
        color = tint,
        modifier = modifier
            .fillMaxWidth()
            .clip(NoteShape)
            .background(tint.copy(alpha = 0.1f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

/** Short text in a light accent pill. */
@Composable
internal fun NotePill(text: String, modifier: Modifier = Modifier) {
    val accent = ZeroTheme.colors.accent
    Text(
        text = text,
        style = ZeroTheme.typography.caption,
        color = accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(PillShape)
            .background(accent.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Message shown for [end]. */
internal fun roomEndText(end: RoomEnd): Int = when (end) {
    RoomEnd.Missing -> R.string.together_end_missing
    RoomEnd.Full -> R.string.together_end_full
    RoomEnd.Locked -> R.string.together_end_locked
    RoomEnd.Kicked -> R.string.together_end_kicked
    RoomEnd.Closed -> R.string.together_end_closed
    RoomEnd.Replaced -> R.string.together_end_replaced
    RoomEnd.Busy -> R.string.together_end_busy
    RoomEnd.Paused -> R.string.together_end_paused
    RoomEnd.Unreachable -> R.string.together_end_unreachable
}

/** Opens the album of a room in the reader, at the given page or at the last one read on this device. */
@Composable
internal fun rememberOpenRoomBook(): (RoomBook, ReadingSpot?) -> Unit {
    val container = appContainer()
    val navigate = LocalNavigate.current
    return { book, spot ->
        val chapter = spot?.chapterId ?: container.history.progress(book.albumId)?.chapterId ?: book.chapterId
        spot?.let(container.together::jumpTo)
        navigate(AppRoute.Reader(book.albumId, chapter))
    }
}

/** Page of [spot], with its chapter when [chapters] holds more than one. */
@Composable
internal fun spotLabel(spot: ReadingSpot, chapters: List<ComicChapter>): String {
    val page = stringResource(R.string.together_page, spot.page + 1)
    val chapter = chapters.firstOrNull { it.id == spot.chapterId }?.takeIf { chapters.size > 1 } ?: return page
    return chapterLabel(chapter) + " · " + page
}

/** Round avatar with the first letter of [name]. */
@Composable
internal fun MemberAvatar(
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    background: Color = ZeroTheme.colors.content.copy(alpha = 0.08f),
    ink: Color = ZeroTheme.colors.contentMuted,
) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.firstLetter(),
            style = ZeroTheme.typography.caption,
            fontWeight = FontWeight.SemiBold,
            color = ink,
            maxLines = 1,
        )
    }
}

private fun String.firstLetter(): String =
    if (isEmpty()) "?" else substring(0, if (this[0].isHighSurrogate() && length > 1) 2 else 1).uppercase()
