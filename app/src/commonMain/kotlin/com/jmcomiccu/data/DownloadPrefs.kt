package com.jmcomiccu.data

import androidx.compose.runtime.Immutable
import com.jmcomiccu.data.download.DownloadSort
import kotlinx.serialization.Serializable

/** Download options. */
@Immutable
@Serializable
data class DownloadPrefs(
    /** Pages of a chapter downloaded at the same time. */
    val concurrency: Int = 3,
    /** Downloads run only on unmetered networks such as Wi-Fi. */
    val wifiOnly: Boolean = false,
    /** Order of the download list. */
    val sort: DownloadSort = DownloadSort.Recent,
)
