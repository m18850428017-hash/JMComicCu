package com.jmcomiccu.comic

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.kazusa.jmcomic.core.cache.KeyValueStore
import io.kazusa.jmcomic.core.runtime.JmxCore
import io.kazusa.jmcomic.core.runtime.JmxCoreConfig
import io.kazusa.jmcomic.core.session.PersistentCookieStore

/** Content language sent with every API request. */
enum class ContentLanguage(val code: String) {
    Simplified("CN"),
    Traditional("TW"),
}

/** Builds the process-wide [JmxCore] backed by SharedPreferences and the cache directory. */
internal fun createComicCore(context: Context, language: () -> ContentLanguage): JmxCore {
    val appContext = context.applicationContext
    val store = SharedPreferencesKeyValueStore(
        appContext.getSharedPreferences(CORE_PREFERENCES, Context.MODE_PRIVATE),
    )
    return JmxCore.create(
        JmxCoreConfig(
            keyValueStore = store,
            cookieStore = PersistentCookieStore(store),
            contentLanguageProvider = { language().code },
            responseCacheDirectory = appContext.cacheDir.resolve(API_CACHE_DIRECTORY).toPath(),
        ),
    )
}

private class SharedPreferencesKeyValueStore(
    private val preferences: SharedPreferences,
) : KeyValueStore {
    override fun getString(key: String): String? = preferences.getString(key, null)

    override fun putString(key: String, value: String?) {
        preferences.edit {
            if (value == null) remove(key) else putString(key, value)
        }
    }
}

private const val CORE_PREFERENCES = "comic_core_state"
private const val API_CACHE_DIRECTORY = "api_json_cache"

/** Coil disk cache directory under the cache directory. */
internal const val IMAGE_CACHE_DIRECTORY = "image_cache"
