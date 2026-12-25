package com.jmcomiccu

import android.app.Application
import android.content.ComponentCallbacks2
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.jmcomiccu.comic.DemoImageFetcher
import com.jmcomiccu.comic.IMAGE_CACHE_DIRECTORY
import com.jmcomiccu.core.AppContainer
import com.jmcomiccu.data.CrashLogger
import okio.Path.Companion.toOkioPath

/** Application entry that owns the dependency container and the shared image loader. */
class ComicApp : Application(), SingletonImageLoader.Factory {
    val container: AppContainer by lazy { AppContainer(this) }

    private var imageLoader: ImageLoader? = null

    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this, container.settings.settings.value.crashLog)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(this, MemoryCachePercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve(IMAGE_CACHE_DIRECTORY).toOkioPath())
                    .maxSizeBytes(DiskCacheBytes)
                    .build()
            }
            .components {
                if (BuildConfig.DEMO_DATA) add(DemoImageFetcher.Factory())
                add(OkHttpNetworkFetcherFactory(callFactory = { container.comicCore.imageHttpClient }))
            }
            .build()
            .also { imageLoader = it }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val cache = imageLoader?.memoryCache ?: return
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) cache.trimToSize(cache.size / 2)
    }

    private companion object {
        const val MemoryCachePercent = 0.25
        const val DiskCacheBytes = 256L * 1024L * 1024L
    }
}
