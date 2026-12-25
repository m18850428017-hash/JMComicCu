package com.jmcomiccu.feature.update

import com.jmcomiccu.data.GithubReleaseChecker
import com.jmcomiccu.feature.settings.AppRepository
import com.zeroui.kit.theme.UiStyle
import com.zeroui.kit.theme.UiStyleSelectable
import com.zeroui.kit.theme.resolveUiStyle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.jmcomiccu.data.ApkDownloadState
import com.jmcomiccu.data.ApkDownloader
import com.jmcomiccu.data.ApkFailure
import com.zeroui.kit.components.LinearProgressIndicator
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.zeroui.kit.components.ButtonVariant
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.zeroui.kit.components.WindowDialog

/**
 * Release notes of [update] with download, install and skip actions.
 *
 * @param onSkip Called with the version the user does not want to be offered again.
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
    val context = LocalContext.current
    val downloader = remember(context) { ApkDownloader(context) }
    val scope = rememberCoroutineScope()
    var state by remember(data) { mutableStateOf<ApkDownloadState>(ApkDownloadState.Idle) }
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
            when (val current = state) {
                is ApkDownloadState.Running -> {
                    Text(
                        text = if (current.progress >= 0f) {
                            stringResource(R.string.update_downloading_percent, (current.progress * 100).roundToInt())
                        } else {
                            stringResource(R.string.update_downloading)
                        },
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = current.progress.coerceAtLeast(0f), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                }
                is ApkDownloadState.Ready -> {
                    Text(
                        text = stringResource(if (current.verified) R.string.update_verified else R.string.update_unverified),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(16.dp))
                }
                is ApkDownloadState.Failed -> {
                    Text(
                        text = stringResource(
                            if (current.reason == ApkFailure.Checksum) R.string.update_checksum_failed else R.string.update_download_failed,
                        ),
                        color = MiuixTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(16.dp))
                }
                ApkDownloadState.Idle -> Unit
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when (val current = state) {
                    ApkDownloadState.Idle -> {
                        TextButton(
                            text = stringResource(R.string.update_skip),
                            onClick = { onSkip(data.versionName) },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.update_action),
                            onClick = {
                                if (data.apkName.isBlank()) {
                                    openDownload(context, data.htmlUrl)
                                    onDismiss()
                                } else {
                                    scope.launch { downloader.download(data) { state = it } }
                                }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    is ApkDownloadState.Running -> TextButton(
                        text = stringResource(R.string.update_background),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    is ApkDownloadState.Ready -> {
                        TextButton(
                            text = stringResource(R.string.cancel),
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.update_install),
                            onClick = {
                                if (downloader.canInstall()) downloader.install(current.uri) else downloader.openInstallPermission()
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    is ApkDownloadState.Failed -> {
                        TextButton(
                            text = stringResource(R.string.update_open_page),
                            onClick = {
                                openDownload(context, data.htmlUrl)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.retry),
                            onClick = { scope.launch { downloader.download(data) { state = it } } },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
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

fun openDownload(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

/** Release checker of this app, looking for the APK built with the same UI style as this build. */
fun releaseChecker(): GithubReleaseChecker = GithubReleaseChecker(
    repository = AppRepository,
    apkSuffix = when {
        UiStyleSelectable -> ""
        resolveUiStyle(UiStyle.Miuix) == UiStyle.Material -> "-material"
        else -> "-miuix"
    },
)
