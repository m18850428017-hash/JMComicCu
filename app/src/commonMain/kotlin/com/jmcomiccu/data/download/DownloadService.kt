package com.jmcomiccu.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jmcomiccu.ComicApp
import com.jmcomiccu.MainActivity
import com.jmcomiccu.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Foreground service with a progress notification while chapters are waiting to download. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val downloads = (application as ComicApp).container.downloads
        if (intent?.action == ActionPauseAll) downloads.pauseAll()
        startForegroundCompat(notification(downloads.albums.value))
        if (watcher == null) {
            watcher = scope.launch {
                combine(downloads.albums, downloads.waitingForNetwork) { albums, blocked -> albums to blocked }.collect { (albums, blocked) ->
                    if (albums.none { it.waiting }) {
                        ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        getSystemService(NotificationManager::class.java).notify(NotificationId, notification(albums, blocked))
                        delay(NotificationIntervalMillis)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        runCatching {
            ServiceCompat.startForeground(this, NotificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        }
            .onFailure { stopSelf() }
    }

    private fun notification(albums: List<AlbumDownload>, blocked: Boolean = false): Notification {
        ensureChannel(this)
        val current = albums.flatMap { album -> album.chapters.map { album to it } }
            .firstOrNull { it.second.status == DownloadStatus.Running }
            ?: albums.flatMap { album -> album.chapters.map { album to it } }.firstOrNull { it.second.waiting }
        val waiting = albums.sumOf { album -> album.chapters.count { it.waiting } }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pause = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadService::class.java).setAction(ActionPauseAll),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val chapter = current?.second
        return NotificationCompat.Builder(this, ChannelId)
            .setSmallIcon(R.drawable.ic_stat_logo)
            .setContentTitle(current?.first?.title ?: getString(R.string.downloads_title))
            .setContentText(
                if (blocked) {
                    getString(R.string.downloads_waiting_wifi, waiting)
                } else {
                    getString(R.string.downloads_notification, chapter?.done ?: 0, chapter?.total ?: 0, waiting)
                },
            )
            .setProgress(if (blocked) 0 else chapter?.total ?: 0, chapter?.done ?: 0, !blocked && (chapter == null || chapter.total == 0))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.downloads_pause_all), pause)
            .build()
    }

    companion object {
        private const val ChannelId = "downloads"
        private const val NotificationId = 4101
        private const val NotificationIntervalMillis = 500L
        private const val ActionPauseAll = "com.jmcomiccu.download.PAUSE_ALL"

        /** Starts the service whenever [downloads] has waiting chapters. */
        fun watch(context: Context, downloads: DownloadRepository, scope: CoroutineScope) {
            val appContext = context.applicationContext
            scope.launch(Dispatchers.Main) {
                downloads.albums
                    .map { albums -> albums.any { it.waiting } }
                    .distinctUntilChanged()
                    .collect { waiting ->
                        if (waiting) {
                            runCatching {
                                ContextCompat.startForegroundService(appContext, Intent(appContext, DownloadService::class.java))
                            }
                        }
                    }
            }
        }

        private fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(ChannelId) != null) return
            manager.createNotificationChannel(
                NotificationChannel(ChannelId, context.getString(R.string.downloads_title), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }
}
