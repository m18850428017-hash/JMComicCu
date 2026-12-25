package com.jmcomiccu.comic

import androidx.compose.runtime.Immutable

/** One API server. */
@Immutable
data class LineHost(
    /** Host name without scheme. */
    val host: String,
    /** Average measured latency; null when not measured. */
    val latencyMillis: Long? = null,
    /** False while the host is held back after failures. */
    val available: Boolean = true,
)

/** Image source offered by the server. */
@Immutable
data class ImageShunt(val id: String, val name: String)

/** API servers, image sources and the current choices. */
@Immutable
data class LineState(
    /** Host picked by hand; null when the API server is chosen automatically. */
    val apiManual: String?,
    /** Host the next API request goes to. */
    val apiCurrent: String?,
    val apiHosts: List<LineHost>,
    /** Image source picked by hand; null when the image server is chosen automatically. */
    val shunt: String?,
    val shunts: List<ImageShunt>,
    /** Host the next image request goes to. */
    val imageCurrent: String?,
)

/** Result of one speed test; [latencyMillis] is null when the host did not answer. */
@Immutable
data class LineProbe(val host: String, val latencyMillis: Long?)

/** API servers and image sources. */
interface LineSource {
    /** Current servers and image sources; loads the remote settings when needed. */
    suspend fun lines(): Outcome<LineState>

    /** Measures every API server. */
    suspend fun probeApiHosts(): List<LineProbe>

    /** Pins the API server to [host]; null returns to automatic choice. */
    fun useApiHost(host: String?): Outcome<Unit>

    /** Uses the image server of image source [id]; null returns to automatic choice. */
    suspend fun useShunt(id: String?): Outcome<Unit>
}
