package com.jmcomiccu.feature.detail

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.jmcomiccu.R
import com.jmcomiccu.comic.OfficialArchive
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.feature.account.appContainer
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.ManagedBottomSheet
import kotlinx.coroutines.launch

/** Extra album actions: follow serial updates and the packaged download. */
@Composable
internal fun AlbumMoreSheet(
    albumId: String,
    title: String,
    onDismiss: () -> Unit,
    onLoginRequired: () -> Unit,
    onTogether: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val container = appContainer()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var archive by remember { mutableStateOf<OfficialArchive?>(null) }
    val signedIn = container.account.account.collectAsStateWithLifecycle().value != null
    val openFailed = stringResource(R.string.archive_open_failed)
    ManagedBottomSheet(onDismiss = onDismiss, title = title) {
        ListSection(title = stringResource(R.string.detail_more)) {
            ListRow(
                title = stringResource(R.string.together_title),
                summary = stringResource(R.string.together_summary),
                onClick = {
                    close {
                        onDismiss()
                        onTogether()
                    }
                },
            )
            ListRow(
                title = stringResource(R.string.album_share_title),
                summary = stringResource(R.string.album_share_summary),
                onClick = { sharing = true },
            )
            ListRow(
                title = stringResource(R.string.tracking_toggle),
                summary = stringResource(R.string.tracking_toggle_summary),
                enabled = !busy,
                onClick = {
                    if (!signedIn) {
                        close(onLoginRequired)
                    } else {
                        busy = true
                        scope.launch {
                            val outcome = container.member.toggleTracking(albumId)
                            busy = false
                            close { onMessage(if (outcome is Outcome.Ok) outcome.value else (outcome as Outcome.Err).message) }
                        }
                    }
                },
            )
            ListRow(
                title = stringResource(R.string.archive_title),
                summary = stringResource(if (busy) R.string.archive_loading else R.string.archive_summary),
                enabled = !busy,
                onClick = {
                    if (!signedIn) {
                        close(onLoginRequired)
                    } else {
                        busy = true
                        scope.launch {
                            when (val outcome = container.member.officialArchive(albumId)) {
                                is Outcome.Ok -> archive = outcome.value
                                is Outcome.Err -> close { onMessage(outcome.message) }
                            }
                            busy = false
                        }
                    }
                },
            )
        }
        Spacer(Modifier.height(16.dp))
        if (sharing) AlbumShareSheet(albumId = albumId, title = title, onDismiss = { sharing = false })
        archive?.let { found ->
            ConfirmDialog(
                title = stringResource(R.string.archive_title),
                message = listOf(found.title, found.size).filter { it.isNotBlank() }.joinToString(" · "),
                confirmText = stringResource(R.string.archive_open),
                onDismiss = { archive = null },
                onConfirm = {
                    archive = null
                    val opened = try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, found.url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        true
                    } catch (_: ActivityNotFoundException) {
                        false
                    }
                    close { if (!opened) onMessage(openFailed) }
                },
            )
        }
    }
}
