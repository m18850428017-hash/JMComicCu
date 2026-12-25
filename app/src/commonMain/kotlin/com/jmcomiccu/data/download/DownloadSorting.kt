package com.jmcomiccu.data.download

import com.jmcomiccu.data.ReadingRecord
import kotlinx.serialization.Serializable

/** Order of the download list. */
@Serializable
enum class DownloadSort {
    /** Last change first. */
    Recent,

    /** Last added first. */
    Added,

    /** Largest first. */
    Size,

    /** By title. */
    Title,
}

/** [albums] in [sort] order; [sizes] holds the bytes of each album by id. */
fun sortDownloads(albums: List<AlbumDownload>, sort: DownloadSort, sizes: Map<String, Long>): List<AlbumDownload> = when (sort) {
    DownloadSort.Recent -> albums.sortedByDescending { maxOf(it.updatedAt, it.addedAt) }
    DownloadSort.Added -> albums.sortedByDescending { it.addedAt }
    DownloadSort.Size -> albums.sortedByDescending { sizes[it.albumId] ?: 0L }
    DownloadSort.Title -> albums.sortedBy { it.title.lowercase() }
}

/**
 * True when every chapter of [album] is downloaded and [record] is on the last page of its last chapter.
 * A record without a page count never counts as finished.
 */
fun isReadToEnd(album: AlbumDownload, record: ReadingRecord?): Boolean {
    if (record == null || album.chapters.isEmpty()) return false
    if (album.chapters.any { it.status != DownloadStatus.Done }) return false
    val last = album.chapters.maxBy { it.number }
    return record.chapterId == last.chapterId && record.pageCount > 0 && record.page >= record.pageCount - 1
}
