package com.jmcomiccu.feature.together

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.data.together.MaxCommentLength
import com.jmcomiccu.data.together.ReadingSpot
import com.jmcomiccu.data.together.RoomComment
import com.jmcomiccu.data.together.TogetherRepository
import com.jmcomiccu.data.together.TogetherRoom
import com.jmcomiccu.data.together.visibleComments
import com.jmcomiccu.feature.comic.CommentField
import com.zeroui.kit.components.Text
import com.zeroui.kit.theme.ZeroTheme

private val CommentShape = RoundedCornerShape(18.dp)

/** Comments on the pages reached so far, newest at the bottom, and the input for the page this device is on. */
@Composable
internal fun TogetherComments(
    together: TogetherRepository,
    room: TogetherRoom,
    chapters: List<ComicChapter>,
    onOpen: (ReadingSpot?) -> Unit,
    modifier: Modifier = Modifier,
    insets: Boolean = true,
) {
    val spot = room.member(room.selfId)?.spot
    val visible = remember(room.comments, room.reached, chapters, spot?.chapterId) {
        visibleComments(room.comments, room.selfId, room.reached, chapters.map { it.id }, spot?.chapterId.orEmpty())
    }
    val hidden = room.comments.size - visible.size
    val list = rememberLazyListState()
    LaunchedEffect(visible.lastOrNull()?.id) {
        together.markRead(visible.map { it.id })
        if (visible.isNotEmpty()) list.animateScrollToItem(0)
    }
    Column(modifier = modifier) {
        LazyColumn(
            state = list,
            reverseLayout = true,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(visible.asReversed(), key = { it.id }) { comment ->
                CommentCard(comment, own = comment.memberId == room.selfId, chapters = chapters, onClick = { onOpen(comment.spot) })
            }
            if (visible.isEmpty()) item(key = "empty") { NoteBox(stringResource(R.string.together_empty)) }
            if (hidden > 0) {
                item(key = "hidden") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        NotePill(stringResource(R.string.together_hidden, hidden))
                    }
                }
            }
        }
        CommentBar(spot, insets, onSend = { text -> spot?.let { together.comment(text, it) } })
    }
}

@Composable
private fun CommentCard(comment: RoomComment, own: Boolean, chapters: List<ComicChapter>, onClick: () -> Unit) {
    val colors = ZeroTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (comment.pending) 0.5f else 1f)
            .clip(CommentShape)
            .background(if (own) colors.accent.copy(alpha = 0.1f) else colors.card)
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MemberAvatar(comment.name, 32.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (own) stringResource(R.string.together_me, comment.name) else comment.name,
                    style = ZeroTheme.typography.label,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                NotePill(spotLabel(comment.spot, chapters))
            }
            Text(text = comment.text, style = ZeroTheme.typography.body)
        }
    }
}

@Composable
private fun CommentBar(spot: ReadingSpot?, insets: Boolean, onSend: (String) -> Unit) {
    val input = rememberTextFieldState()
    val ready = spot != null && input.text.isNotBlank()
    val send: () -> Unit = {
        if (ready) {
            onSend(input.text.toString())
            input.clearText()
        }
    }
    val placeholder = if (spot != null) {
        stringResource(R.string.together_comment_hint, spot.page + 1)
    } else {
        stringResource(R.string.together_not_reading)
    }
    CommentField(
        state = input,
        placeholder = placeholder,
        canSend = ready,
        onSend = send,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (insets) Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)) else Modifier),
        enabled = spot != null,
        inputTransformation = InputTransformation.maxLengthTrim(MaxCommentLength),
        sendOnEnter = true,
    )
}
