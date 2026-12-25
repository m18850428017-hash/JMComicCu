package com.jmcomiccu.comic

import coil3.ImageLoader
import coil3.PlatformContext
import com.jmcomiccu.platform.coilPlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import com.jmcomiccu.core.AppContainer
import io.kazusa.jmcomic.core.platform.child
import okio.Path

private const val MemoryCachePercent = 0.25
private const val DiskCacheBytes = 256L * 1024L * 1024L

/** Builds the shared Coil image loader using the core image HTTP client. */
fun buildImageLoader(container: AppContainer, cacheDir: Path): ImageLoader =
    ImageLoader.Builder(coilPlatformContext)
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(coilPlatformContext, MemoryCachePercent)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.child(IMAGE_CACHE_DIRECTORY))
                .maxSizeBytes(DiskCacheBytes)
                .build()
        }
        .components {
            add(NetworkImageFetcher.Factory { container.comicCore.imageHttpClient })
        }
        .build()

/** Installs the loader as the process-wide singleton. */
fun installImageLoader(loader: ImageLoader) {
    SingletonImageLoader.setUnsafe(loader)
}
