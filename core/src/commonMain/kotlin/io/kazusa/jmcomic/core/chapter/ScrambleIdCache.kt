package io.kazusa.jmcomic.core.chapter

import com.jmcomiccu.platform.platformSync

class ScrambleIdCache {
    private val lock = Any()
    private val byPhotoId = linkedMapOf<String, Int>()

    fun get(photoId: String): Int? = platformSync(lock) { byPhotoId[photoId] }

    fun get(photoId: String, albumId: String?): Int? = platformSync(lock) {
        byPhotoId[photoId] ?: albumId?.let { byPhotoId[it] }
    }

    fun put(photoId: String, scrambleId: Int, albumId: String? = null) {
        platformSync(lock) {
            byPhotoId[photoId] = scrambleId
            if (!albumId.isNullOrBlank()) {
                byPhotoId[albumId] = scrambleId
            }
            while (byPhotoId.size > MAX_ENTRIES) {
                val eldest = byPhotoId.entries.iterator()
                if (!eldest.hasNext()) break
                eldest.next()
                eldest.remove()
            }
        }
    }

    fun clear() = platformSync(lock) { byPhotoId.clear() }

    fun size(): Int = platformSync(lock) { byPhotoId.size }

    private companion object {
        const val MAX_ENTRIES = 512
    }
}
