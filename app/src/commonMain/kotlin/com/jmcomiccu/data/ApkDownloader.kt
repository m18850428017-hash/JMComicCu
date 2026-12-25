package com.jmcomiccu.data

import com.jmcomiccu.platform.AppContext

/** Stage of an update download. */
sealed interface ApkDownloadState {
    data object Idle : ApkDownloadState

    /** [progress] from 0 to 1; negative while the size is unknown. */
    data class Running(val progress: Float) : ApkDownloadState

    /** Downloaded and checked; [verified] is false when the release has no checksum list. */
    data class Ready(val fileName: String, val verified: Boolean) : ApkDownloadState

    data class Failed(val reason: ApkFailure) : ApkDownloadState
}

/** Cause of a failed update download. */
enum class ApkFailure { Download, Checksum }

/**
 * Update download on iOS. Sideloaded iOS apps cannot silently install an update, so the update
 * dialog opens the release page instead. The API stays available for shared UI code.
 */
class ApkDownloader(context: AppContext) {
    suspend fun download(update: AvailableUpdate, onState: (ApkDownloadState) -> Unit): ApkDownloadState {
        val state = ApkDownloadState.Failed(ApkFailure.Download)
        onState(state)
        return state
    }

    fun canInstall(): Boolean = false

    fun openInstallPermission() = Unit

    fun install(fileName: String) = Unit
}
