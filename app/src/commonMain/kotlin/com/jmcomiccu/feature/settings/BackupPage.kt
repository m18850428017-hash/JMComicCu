package com.jmcomiccu.feature.settings

import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.data.backup.BackupPreview
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.platform.AppEnvironment
import com.jmcomiccu.platform.appContext
import com.jmcomiccu.platform.pickDocumentBytes
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.PreferenceIcon
import com.zeroui.kit.components.SettingIcons
import com.zeroui.kit.components.Text
import com.zeroui.kit.theme.ZeroTheme
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.platform.ensureDirectory
import io.kazusa.jmcomic.core.platform.writeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** Export of local data to a file and restore from such a file. */
@Composable
fun BackupPage(pad: PaddingValues) {
    val context = LocalContext.current
    val backup = appContainer().backup
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Pair<String, BackupPreview>?>(null) }
    val exportedText = stringResource(R.string.backup_exported)
    val failedText = stringResource(R.string.backup_failed)
    val invalidText = stringResource(R.string.backup_invalid)
    val restoredFormat = stringResource(R.string.backup_restored)

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pad) {
        item(key = "actions") {
            ListSection(title = stringResource(R.string.backup_title)) {
                ListRow(
                    title = stringResource(R.string.backup_export),
                    summary = stringResource(R.string.backup_export_summary),
                    startAction = { PreferenceIcon(SettingIcons.backup) },
                    onClick = {
                        scope.launch {
                            val path = withContext(Dispatchers.Default) {
                                runCatching {
                                    val text = backup.export()
                                    val dir = appContext.filesDir.child("backups").apply { ensureDirectory() }
                                    val file = dir.child(backupFileName())
                                    file.writeText(text)
                                    file
                                }.getOrNull()
                            }
                            if (path == null) {
                                context.toast(failedText)
                            } else {
                                context.toast(exportedText)
                                AppEnvironment.shareFile(path.toString())
                            }
                        }
                    },
                )
                ListRow(
                    title = stringResource(R.string.backup_restore),
                    summary = stringResource(R.string.backup_restore_summary),
                    startAction = { PreferenceIcon(SettingIcons.importData) },
                    onClick = {
                        scope.launch {
                            val text = withContext(Dispatchers.Default) {
                                pickDocumentBytes()?.decodeToString()
                            }
                            val preview = text?.let(backup::preview)
                            when {
                                text == null -> context.toast(failedText)
                                preview == null -> context.toast(invalidText)
                                else -> pending = text to preview
                            }
                        }
                    },
                )
            }
        }
        item(key = "note") {
            Text(
                text = stringResource(R.string.backup_note),
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
            )
        }
    }

    pending?.let { (text, preview) ->
        ConfirmDialog(
            title = stringResource(R.string.backup_restore),
            message = previewText(preview),
            confirmText = stringResource(R.string.backup_restore_do),
            onDismiss = { pending = null },
            onConfirm = {
                pending = null
                val result = backup.restore(text)
                if (result == null) {
                    context.toast(invalidText)
                } else {
                    context.toast(com.zeroui.kit.formatTemplate(restoredFormat, arrayOf(result.shelfAdded, result.historyAdded)))
                }
            },
        )
    }
}

@Composable
private fun previewText(preview: BackupPreview): String {
    val context = LocalContext.current
    val time = if (preview.createdAt > 0) {
        DateUtils.formatDateTime(context, preview.createdAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR)
    } else {
        "-"
    }
    val lines = buildList {
        add(stringResource(R.string.backup_preview_time, time, preview.appVersion.ifBlank { "-" }))
        add(stringResource(R.string.backup_preview_counts, preview.shelfAlbums, preview.historyRecords))
        if (preview.hasSettings) add(stringResource(R.string.backup_preview_settings))
        if (preview.hasTaste) add(stringResource(R.string.backup_preview_taste))
        if (preview.hasReadingTime) add(stringResource(R.string.backup_preview_reading_time))
    }
    return lines.joinToString("\n")
}

private fun backupFileName(): String {
    val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    return "jmcomiccu-backup-" +
        now.year.toString().padStart(4, '0') +
        (now.month.ordinal + 1).toString().padStart(2, '0') +
        now.day.toString().padStart(2, '0') + "-" +
        now.hour.toString().padStart(2, '0') +
        now.minute.toString().padStart(2, '0') + ".json"
}
