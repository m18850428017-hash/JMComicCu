package com.jmcomiccu.comic

import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.KeyValuePrefs
import io.kazusa.jmcomic.core.cache.KeyValueStore
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.runtime.JmxCore
import io.kazusa.jmcomic.core.runtime.JmxCoreConfig
import io.kazusa.jmcomic.core.session.PersistentCookieStore

/** Content language sent with every API request. */
enum class ContentLanguage(val code: String) {
    Simplified("CN"),
    Traditional("TW"),
}

/** Builds the process-wide [JmxCore] backed by preferences and the cache directory. */
internal fun createComicCore(context: AppContext, language: () -> ContentLanguage): JmxCore {
    val appContext = context.applicationContext
    val prefs = appContext.preferences(CORE_PREFERENCES)
    val store = PreferencesKeyValueStore(prefs)
    return JmxCore.create(
        JmxCoreConfig(
            keyValueStore = store,
            cookieStore = PersistentCookieStore(store),
            contentLanguageProvider = { language().code },
            responseCacheDirectory = appContext.cacheDir.child(API_CACHE_DIRECTORY),
        ),
    )
}

private class PreferencesKeyValueStore(
    private val preferences: KeyValuePrefs,
) : KeyValueStore {
    override fun getString(key: String): String? = preferences.getString(key)

    override fun putString(key: String, value: String?) {
        if (value == null) preferences.remove(key) else preferences.putString(key, value)
    }
}

private const val CORE_PREFERENCES = "comic_core_state"
private const val API_CACHE_DIRECTORY = "api_json_cache"

/** Coil disk cache directory under the cache directory. */
internal const val IMAGE_CACHE_DIRECTORY = "image_cache"
