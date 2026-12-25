package com.jmcomiccu.data.download

import androidx.compose.runtime.Immutable
import com.jmcomiccu.comic.ReaderChapter
import io.kazusa.jmcomic.core.image.ImagePlan
import kotlinx.serialization.Serializable
import java.io.File

/** Stage of one chapter download. */
@Serializable
enum class DownloadStatus { Queued, Running, Paused, Failed, Done }

/** One chapter in the download list. */
@Immutable
@Serializable
data class ChapterDownload(
    val chapterId: String,
    val number: Int,
    val name: String? = null,
    val status: DownloadStatus = DownloadStatus.Queued,
    val total: Int = 0,
    val done: Int = 0,
    val error: String? = null,
) {
    val waiting: Boolean get() = status == DownloadStatus.Queued || status == DownloadStatus.Running
}

/** Downloaded chapters of one album. */
@Immutable
@Serializable
data class AlbumDownload(
    val albumId: String,
    val title: String,
    val coverUrl: String,
    val author: String = "",
    /** True when the album has more than one chapter. */
    val multiChapter: Boolean = false,
    val chapters: List<ChapterDownload> = emptyList(),
    val addedAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val doneCount: Int get() = chapters.count { it.status == DownloadStatus.Done }
    val waiting: Boolean get() = chapters.any { it.waiting }
    val failed: Boolean get() = chapters.any { it.status == DownloadStatus.Failed }
    val pausedCount: Int get() = chapters.count { it.status == DownloadStatus.Paused || it.status == DownloadStatus.Failed }

    fun chapter(chapterId: String): ChapterDownload? = chapters.firstOrNull { it.chapterId == chapterId }
}

/** Stored page of a downloaded chapter with the data needed to restore it. */
@Serializable
data class StoredPage(
    val file: String,
    val sourceUrl: String,
    val albumId: Int,
    val scrambleId: Int,
    val filename: String,
    val extension: String? = null,
    val displayFilename: String,
    val isGif: Boolean,
    val segmentCount: Int,
    val cacheKey: String,
) {
    fun plan(): ImagePlan = ImagePlan(
        sourceUrl = sourceUrl,
        albumId = albumId,
        scrambleId = scrambleId,
        filename = filename,
        extension = extension,
        displayFilename = displayFilename,
        isGif = isGif,
        segmentCount = segmentCount,
        cacheKey = cacheKey,
    )

    companion object {
        fun of(file: String, plan: ImagePlan): StoredPage = StoredPage(
            file = file,
            sourceUrl = plan.sourceUrl,
            albumId = plan.albumId,
            scrambleId = plan.scrambleId,
            filename = plan.filename,
            extension = plan.extension,
            displayFilename = plan.displayFilename,
            isGif = plan.isGif,
            segmentCount = plan.segmentCount,
            cacheKey = plan.cacheKey,
        )
    }
}

/** Downloads the bytes of an image. */
fun interface PageFetcher {
    suspend fun fetch(url: String, headers: Map<String, String>): ByteArray
}

/** Read access to downloaded chapters. */
interface OfflineLibrary {
    fun album(albumId: String): AlbumDownload?

    /** Pages of a downloaded chapter, or null when it is not fully downloaded. */
    suspend fun offlineChapter(chapterId: String): ReaderChapter?
}

/** One page file of an export: folder names, file name without extension, and the stored page. */
data class ExportEntry(
    val folder: List<String>,
    val name: String,
    val file: File,
    val plan: ImagePlan,
)
