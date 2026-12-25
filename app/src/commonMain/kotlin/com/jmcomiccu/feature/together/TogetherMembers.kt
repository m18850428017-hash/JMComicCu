package com.jmcomiccu.feature.together

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.data.together.ReadingSpot
import com.jmcomiccu.data.together.RoomMember
import com.jmcomiccu.data.together.RoomRoute
import com.jmcomiccu.data.together.TogetherRepository
import com.jmcomiccu.data.together.TogetherRoom
import com.zeroui.kit.components.Badge
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.settings.AppSiteUrl
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.DropdownPreference
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.theme.ZeroTheme

/** Invite code, members and room settings. */
@Composable
internal fun TogetherMembers(
    together: TogetherRepository,
    room: TogetherRoom,
    chapters: List<ComicChapter>,
    onOpen: (ReadingSpot?) -> Unit,
    modifier: Modifier = Modifier,
    insets: Boolean = true,
) {
    var kicking by remember { mutableStateOf<RoomMember?>(null) }
    var closing by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .then(if (insets) Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)) else Modifier)
            .padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InviteCard(room.code)
        SectionTitle(
            stringResource(R.string.together_members, room.members.size, room.seats),
            insideMargin = PaddingValues(horizontal = 16.dp),
        )
        ListCard {
            room.members.forEach { member ->
                MemberRow(
                    member = member,
                    room = room,
                    chapters = chapters,
                    onJump = { member.spot?.let(onOpen) },
                    onFollow = { together.follow(member.id.takeIf { it != room.following }) },
                    onKick = { kicking = member },
                )
            }
        }
        ListCard {
            if (room.isHost) {
                SwitchPreference(
                    checked = room.locked,
                    onCheckedChange = together::setLocked,
                    title = stringResource(R.string.together_lock),
                    summary = stringResource(R.string.together_lock_summary),
                )
            }
            RoutePreference(together)
        }
        TextButton(
            text = stringResource(R.string.together_open_book),
            onClick = { onOpen(null) },
            variant = ButtonVariant.Primary,
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(
            text = stringResource(if (room.isHost) R.string.together_close else R.string.together_leave),
            onClick = { if (room.isHost) closing = true else together.leave() },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    kicking?.let { member ->
        ConfirmDialog(
            title = stringResource(R.string.together_kick),
            message = stringResource(R.string.together_kick_message, member.name),
            onDismiss = { kicking = null },
            onConfirm = {
                kicking = null
                together.kick(member.id)
            },
        )
    }
    if (closing) {
        ConfirmDialog(
            title = stringResource(R.string.together_close),
            message = stringResource(R.string.together_close_message),
            onDismiss = { closing = false },
            onConfirm = {
                closing = false
                together.leave()
            },
        )
    }
}

@Composable
private fun RoutePreference(together: TogetherRepository) {
    val route by together.route.collectAsState()
    val routes = RoomRoute.entries
    DropdownPreference(
        items = routes.map { stringResource(it.label) },
        selectedIndex = routes.indexOf(route),
        onSelectedIndexChange = { together.setRoute(routes[it]) },
        title = stringResource(R.string.together_route),
        summary = stringResource(
            when (route) {
                RoomRoute.Auto -> R.string.together_route_auto_summary
                RoomRoute.Direct -> R.string.together_route_direct_summary
                RoomRoute.Cloud -> R.string.together_route_cloud_summary
            },
        ),
    )
}

private val RoomRoute.label: Int
    get() = when (this) {
        RoomRoute.Auto -> R.string.together_route_auto
        RoomRoute.Direct -> R.string.together_direct
        RoomRoute.Cloud -> R.string.together_route_cloud
    }

@Composable
private fun InviteCard(code: String) {
    val context = LocalContext.current
    val invites = appContainer().invites
    val copied = stringResource(R.string.together_copied)
    val message = stringResource(R.string.together_share_text, code, AppSiteUrl)
    val accent = ZeroTheme.colors.accent
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NoteShape)
            .background(accent.copy(alpha = 0.1f))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = stringResource(R.string.together_code), style = ZeroTheme.typography.label, color = accent)
        Text(
            text = code,
            style = ZeroTheme.typography.title,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            maxLines = 1,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
                TextButton(
                    text = stringResource(R.string.together_copy),
                    onClick = {
                        invites.copy(message)
                        Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.together_share),
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
                        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    variant = ButtonVariant.Primary,
                    modifier = Modifier.weight(1f),
                )
            }
    }
}

@Composable
private fun MemberRow(
    member: RoomMember,
    room: TogetherRoom,
    chapters: List<ComicChapter>,
    onJump: () -> Unit,
    onFollow: () -> Unit,
    onKick: () -> Unit,
) {
    val self = member.id == room.selfId
    val spot = member.spot
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !self && spot != null, onClick = onJump)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MemberAvatar(member.name, 36.dp, Modifier.alpha(if (member.online) 1f else 0.5f))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (self) stringResource(R.string.together_me, member.name) else member.name,
                    style = ZeroTheme.typography.body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (member.id == room.hostId) Badge(stringResource(R.string.together_host))
                if (member.direct) Badge(stringResource(R.string.together_direct), accent = false)
            }
            Text(
                text = when {
                    !member.online -> stringResource(R.string.together_offline)
                    member.following == room.selfId -> stringResource(R.string.together_follows_you)
                    spot == null -> stringResource(R.string.together_not_reading)
                    else -> spotLabel(spot, chapters)
                },
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!self) {
            if (member.following != room.selfId) {
                val followed = room.following == member.id
                RowAction(stringResource(if (followed) R.string.together_following else R.string.together_follow), followed, onFollow)
            }
            if (room.isHost) RowAction(stringResource(R.string.together_kick_short), active = false, onClick = onKick)
        }
    }
}

@Composable
private fun RowAction(text: String, active: Boolean, onClick: () -> Unit) {
    val ink = if (active) ZeroTheme.colors.accent else ZeroTheme.colors.content
    Text(
        text = text,
        style = ZeroTheme.typography.caption,
        fontWeight = FontWeight.Medium,
        color = ink,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(ink.copy(alpha = if (active) 0.12f else 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}
