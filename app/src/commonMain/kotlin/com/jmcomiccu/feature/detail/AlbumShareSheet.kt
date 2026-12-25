package com.jmcomiccu.feature.detail

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.settings.AppSiteUrl
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.theme.ZeroTheme

/** Share page of an album: previews the text with the title and download link, then copies or sends it. */
@Composable
internal fun AlbumShareSheet(albumId: String, title: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val invites = appContainer().invites
    val message = stringResource(R.string.album_share_text, title, albumId, AppSiteUrl)
    val copied = stringResource(R.string.album_share_copied)
    val accent = ZeroTheme.colors.accent
    ManagedBottomSheet(onDismiss = onDismiss, title = stringResource(R.string.album_share_title)) {
        Text(
            text = message,
            style = ZeroTheme.typography.body,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(accent.copy(alpha = 0.1f))
                .padding(16.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            TextButton(
                text = stringResource(R.string.album_share_copy),
                onClick = {
                    invites.copy(message)
                    Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(R.string.album_share_send),
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
                    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
                variant = ButtonVariant.Primary,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}
