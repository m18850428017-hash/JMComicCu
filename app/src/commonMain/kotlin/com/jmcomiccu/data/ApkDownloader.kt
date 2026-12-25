package com.jmcomiccu.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Stage of an update download. */
sealed interface ApkDownloadState {
    data object Idle : ApkDownloadState

    /** [progress] from 0 to 1; negative while the size is unknown. */
    data class Running(val progress: Float) : ApkDownloadState

    /** Downloaded and checked; [verified] is false when the release has no checksum list. */
    data class Ready(val uri: Uri, val verified: Boolean) : ApkDownloadState

    data class Failed(val reason: ApkFailure) : ApkDownloadState
}

/** Cause of a failed update download. */
enum class ApkFailure { Download, Checksum }

/** Downloads release APKs with the system download manager and opens the installer. */
class ApkDownloader(context: Context) {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(DownloadManager::class.java)

    /** Downloads [update], reporting each stage to [onState]; returns the final state. */
    suspend fun download(update: AvailableUpdate, onState: (ApkDownloadState) -> Unit): ApkDownloadState {
        val name = update.apkName.ifBlank { "JMComicCu-${update.versionName}.apk" }
        val folder = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return fail(onState, ApkFailure.Download)
        withContext(Dispatchers.IO) { folder.listFiles { file -> file.name.endsWith(".apk") }?.forEach { it.delete() } }
        val target = File(folder, name)
        val id = manager.enqueue(
            DownloadManager.Request(update.downloadUrl.toUri())
                .setTitle(name)
                .setMimeType(ApkMime)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationUri(Uri.fromFile(target)),
        )
        onState(ApkDownloadState.Running(-1f))
        while (true) {
            val row = query(id) ?: return fail(onState, ApkFailure.Download)
            when (row.status) {
                DownloadManager.STATUS_SUCCESSFUL -> break
                DownloadManager.STATUS_FAILED -> return fail(onState, ApkFailure.Download)
                else -> onState(ApkDownloadState.Running(if (row.total > 0) row.done.toFloat() / row.total else -1f))
            }
            delay(PollMillis)
        }
        val expected = update.checksumUrl.takeIf { it.isNotBlank() }?.let { fetchExpected(it, name) }
        if (expected != null && !expected.equals(sha256(target), ignoreCase = true)) {
            manager.remove(id)
            return fail(onState, ApkFailure.Checksum)
        }
        val uri = manager.getUriForDownloadedFile(id) ?: return fail(onState, ApkFailure.Download)
        return ApkDownloadState.Ready(uri, verified = expected != null).also(onState)
    }

    /** True when this app may open the package installer. */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opens the system page that allows this app to install packages. */
    fun openInstallPermission() {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** Opens the package installer for [uri]. */
    fun install(uri: Uri) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, ApkMime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun fail(onState: (ApkDownloadState) -> Unit, reason: ApkFailure): ApkDownloadState =
        ApkDownloadState.Failed(reason).also(onState)

    private class Row(val status: Int, val done: Long, val total: Long)

    private fun query(id: Long): Row? = manager.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        Row(
            status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
            done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
            total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
        )
    }

    private suspend fun fetchExpected(url: String, name: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = TimeoutMillis
            connection.readTimeout = TimeoutMillis
            try {
                checksumFor(connection.inputStream.bufferedReader().use { it.readText() }, name)
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    private suspend fun sha256(file: File): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val ApkMime = "application/vnd.android.package-archive"
        private const val PollMillis = 400L
        private const val TimeoutMillis = 8_000
        private val Whitespace = Regex("""\s+""")

        /** Hash of [name] in a sha256sum listing; null when the file is not listed. */
        fun checksumFor(listing: String, name: String): String? = listing.lineSequence()
            .map { it.trim().split(Whitespace, limit = 2) }
            .firstOrNull { it.size == 2 && it[1].removePrefix("*") == name }
            ?.get(0)
            ?.takeIf { it.length == 64 }
    }
}
