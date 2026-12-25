package com.jmcomiccu.data.download

import com.jmcomiccu.platform.AppContext
import kotlinx.coroutines.CoroutineScope

/**
 * Android foreground-service bridge. iOS runs downloads inside the app process; the repository
 * already persists its queue, so there is no background service to start here.
 */
object DownloadService {
    fun watch(context: AppContext, downloads: DownloadRepository, scope: CoroutineScope) = Unit
}
