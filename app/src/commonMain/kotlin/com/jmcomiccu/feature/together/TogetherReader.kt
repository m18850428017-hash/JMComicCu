package com.jmcomiccu.feature.together

import com.jmcomiccu.platform.platformCurrentTimeMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.data.together.ReadingPlace
import com.jmcomiccu.data.together.ReadingSpot
import com.jmcomiccu.data.together.RoomComment
import com.jmcomiccu.data.together.RoomMember
import com.jmcomiccu.data.together.TogetherRepository
import com.jmcomiccu.data.together.TogetherRoom
import com.jmcomiccu.data.together.visibleComments
import com.zeroui.kit.components.Text
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val QuietMillis = 900L
private const val BubbleMillis = 6_000L
private const val MaxBubbles = 3
private val BubbleWidth = 260.dp
private val TrackAvatar = 20.dp
private val Shade = Color.Black.copy(alpha = 0.55f)

/**
 * Connects the reader with its room: shares the visible page, carries out jumps and follows another member.
 * Following ends when the reader is moved to another chapter or to a page for which [samePlace] is false.
 *
 * @param strip state of the vertical strip; null when the reader shows one screen per page.
 * @param spots visible page of the reader.
 * @param openChapter opens another chapter at a page.
 * @param scrollTo shows a page of the open chapter.
 */
@Composable
internal fun TogetherReaderEffects(
    together: TogetherRepository,
    room: TogetherRoom?,
    albumId: String,
    chapterId: String,
    chapters: List<ComicChapter>,
    pageCount: Int,
    strip: LazyListState?,
    currentPage: () -> Int,
    spots: StateFlow<ReadingSpot?>,
    samePlace: (Int, Int) -> Boolean,
    openChapter: (ReadingSpot) -> Unit,
    scrollTo: suspend (Int) -> Unit,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (room == null || !lifecycle.isAtLeast(Lifecycle.State.RESUMED)) return
    val page by rememberUpdatedState(currentPage)
    val tracked = strip?.takeIf { pageCount > 0 && room.others.any { it.online && it.following == room.selfId } }
    LaunchedEffect(together, albumId, spots, tracked) {
        val visible = spots.filterNotNull()
        if (tracked == null) {
            visible.collect { together.report(albumId, it) }
        } else {
            val shares = snapshotFlow { page().let { it to tracked.shareOf(it) } }
            combine(visible, shares) { spot, (at, share) -> ReadingPlace(spot, share).takeIf { spot.page == at } }
                .filterNotNull()
                .collect { together.report(albumId, it.spot, it.share) }
        }
    }

    val jump by together.jump.collectAsStateWithLifecycle()
    val followed = room.member(room.following)?.spot
    val target = jump ?: followed
    var quietUntil by remember { mutableLongStateOf(0L) }
    val glided = remember { mutableIntStateOf(-1) }
    val expected = remember(room.following) { mutableStateOf(chapterId) }
    LaunchedEffect(target, chapterId, pageCount, chapters.size) {
        val spot = target ?: return@LaunchedEffect
        quietUntil = platformCurrentTimeMillis() + QuietMillis
        if (spot.chapterId != chapterId) {
            if (jump == null && expected.value != chapterId) {
                together.follow(null)
            } else if (chapters.any { it.id == spot.chapterId }) {
                expected.value = spot.chapterId
                openChapter(spot)
            } else if (chapters.isNotEmpty()) {
                together.jumpDone(spot)
            }
            return@LaunchedEffect
        }
        expected.value = chapterId
        if (pageCount == 0 || (jump == null && strip != null && together.lead.value?.share != null)) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        val goal = spot.page.coerceIn(0, pageCount - 1)
        try {
            if (currentPage() != goal) scrollTo(goal)
        } finally {
            quietUntil = platformCurrentTimeMillis() + QuietMillis
            together.jumpDone(spot)
        }
    }

    LaunchedEffect(strip, room.following, chapterId, pageCount) {
        if (strip == null || room.following == null || pageCount == 0) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        val place = { at: ReadingPlace? ->
            at?.takeIf { it.share != null && it.spot.chapterId == chapterId && it.spot.page < pageCount }
        }
        var settled: ReadingPlace? = null
        while (true) {
            together.lead.first { place(it) != null && it != settled }
            snapshotFlow { strip.isScrollInProgress }.first { !it }
            try {
                settled = strip.glide(target = { place(together.lead.value) }, onMove = { glided.intValue = page() })
            } catch (_: CancellationException) {
                ensureActive()
                withFrameNanos { }
            }
        }
    }

    val leader by rememberUpdatedState(followed)
    val near by rememberUpdatedState(samePlace)
    LaunchedEffect(room.following, chapterId) {
        if (room.following == null) return@LaunchedEffect
        snapshotFlow { page() }.drop(1).collect { visible ->
            val at = leader ?: return@collect
            val quiet = visible == glided.intValue || platformCurrentTimeMillis() < quietUntil
            if (!quiet && (at.chapterId != chapterId || !near(visible, at.page))) together.follow(null)
        }
    }
}

/** Number of comments on reached pages that have not been read yet. */
internal fun TogetherRoom.unreadCount(chapters: List<ComicChapter>, chapterId: String): Int =
    visibleComments(comments, selfId, reached, chapters.map { it.id }, chapterId).count { it.id !in read }

/** Members at the corner of the reader, with new comments above them for a few seconds. */
@Composable
internal fun TogetherOverlay(
    room: TogetherRoom,
    chapters: List<ComicChapter>,
    chapterId: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible = remember(room.comments, room.reached, chapters, chapterId) {
        visibleComments(room.comments, room.selfId, room.reached, chapters.map { it.id }, chapterId)
    }
    val announced = remember(room.code) { HashSet<String>() }
    val bubbles = remember(room.code) { mutableStateListOf<RoomComment>() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(visible) {
        val fresh = visible.filter { it.id !in room.read && announced.add(it.id) }.takeLast(MaxBubbles)
        if (fresh.isEmpty()) return@LaunchedEffect
        bubbles += fresh
        while (bubbles.size > MaxBubbles) bubbles.removeAt(0)
        scope.launch {
            delay(BubbleMillis)
            bubbles.removeAll(fresh)
        }
    }
    val ownPage = room.member(room.selfId)?.spot
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        bubbles.forEach { comment -> CommentBubble(comment, chapters, showSpot = comment.spot != ownPage, onClick = onOpen) }
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(Shade)
                .clickable(onClick = onOpen)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            room.others.ifEmpty { room.members }.forEach { member ->
                MemberPage(member, chapterId, followed = member.id == room.following)
            }
        }
    }
}

@Composable
private fun MemberPage(member: RoomMember, chapterId: String, followed: Boolean) {
    Row(
        modifier = Modifier.alpha(if (member.online) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MemberAvatar(
            name = member.name,
            size = TrackAvatar,
            background = if (followed) ZeroTheme.colors.accent else Color.White.copy(alpha = 0.25f),
            ink = if (followed) ZeroTheme.colors.onAccent else Color.White,
        )
        Text(
            text = member.spot?.takeIf { it.chapterId == chapterId }?.let { "${it.page + 1}" } ?: "–",
            style = ZeroTheme.typography.caption,
            color = Color.White,
            modifier = Modifier.padding(end = 2.dp),
        )
    }
}

@Composable
private fun CommentBubble(comment: RoomComment, chapters: List<ComicChapter>, showSpot: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .widthIn(max = BubbleWidth)
            .clip(RoundedCornerShape(14.dp))
            .background(Shade)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = if (showSpot) comment.name + "  " + spotLabel(comment.spot, chapters) else comment.name,
            style = ZeroTheme.typography.caption,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.7f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(text = comment.text, style = ZeroTheme.typography.label, color = Color.White, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** Avatars of the members reading the open chapter, placed along the page slider. */
@Composable
internal fun PeerTrack(room: TogetherRoom, chapterId: String, pageCount: Int, onPick: (ReadingSpot) -> Unit, modifier: Modifier = Modifier) {
    val peers = room.others.filter { it.online && it.spot?.chapterId == chapterId }
    if (peers.isEmpty() || pageCount < 2) return
    BoxWithConstraints(modifier.fillMaxWidth().height(TrackAvatar + 4.dp)) {
        val travel = maxWidth - TrackAvatar
        peers.forEach { member ->
            val spot = member.spot ?: return@forEach
            MemberAvatar(
                name = member.name,
                size = TrackAvatar,
                modifier = Modifier
                    .offset(x = travel * (spot.page.toFloat() / (pageCount - 1)).coerceIn(0f, 1f))
                    .clip(CircleShape)
                    .clickable { onPick(spot) },
                background = ZeroTheme.colors.accent,
                ink = ZeroTheme.colors.onAccent,
            )
        }
    }
}
