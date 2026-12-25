package com.jmcomiccu.feature.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.data.AvailableUpdate
import com.jmcomiccu.data.GithubReleaseChecker
import com.jmcomiccu.feature.settings.AppRepository
import com.jmcomiccu.platform.AppContext
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.WindowDialog
import com.zeroui.kit.theme.UiStyle
import com.zeroui.kit.theme.UiStyleSelectable
import com.zeroui.kit.theme.resolveUiStyle
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Release notes of [update] with an action that opens the release page. iOS cannot install an
 * update without re-signing, so every update is installed manually by the user.
 */
@Composable
fun UpdateDialog(
    update: AvailableUpdate?,
    onDismiss: () -> Unit,
    onSkip: (String) -> Unit,
) {
    val last = remember { mutableStateOf<AvailableUpdate?>(null) }
    if (update != null && update != last.value) last.value = update
    val data = last.value
    val noNotes = stringResource(R.string.update_no_notes)

    WindowDialog(
        show = update != null,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.update_log_title),
        summary = data?.let { "v${it.versionName}" },
    ) {
        if (data == null) return@WindowDialog
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (data.releaseNotes.isBlank()) {
                    Text(text = noNotes, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                } else {
                    MarkdownText(markdown = data.releaseNotes, modifier = Modifier.fillMaxWidth())
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = stringResource(R.string.update_skip),
                    onClick = { onSkip(data.versionName) },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.update_open_page),
                    onClick = {
                        openDownload(com.jmcomiccu.platform.appContext, data.htmlUrl)
                        onDismiss()
                    },
                    variant = ButtonVariant.Primary,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
fun UpdateMessageDialog(
    title: String,
    message: String?,
    onDismiss: () -> Unit,
) {
    val last = remember { mutableStateOf("") }
    if (!message.isNullOrEmpty()) last.value = message

    WindowDialog(
        show = message != null,
        onDismissRequest = onDismiss,
        title = title,
        summary = last.value,
    ) {
        TextButton(
            text = stringResource(R.string.ok),
            onClick = onDismiss,
            variant = ButtonVariant.Primary,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

fun openDownload(context: AppContext, url: String) {
    context.openUrl(url)
}

/** Release checker of this app. */
fun releaseChecker(): GithubReleaseChecker = GithubReleaseChecker(
    repository = AppRepository,
    apkSuffix = when {
        UiStyleSelectable -> ""
        resolveUiStyle(UiStyle.Miuix) == UiStyle.Material -> "-material"
        else -> ""
    },
)
