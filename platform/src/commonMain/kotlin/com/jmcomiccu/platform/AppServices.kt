package com.jmcomiccu.platform

import okio.Path
import okio.Path.Companion.toPath

/** Persistent string preferences (backed by NSUserDefaults on iOS). */
interface KeyValuePrefs {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
    fun remove(key: String)
    fun clear()
}

expect fun createKeyValuePrefs(name: String): KeyValuePrefs
expect fun createWidgetPrefs(): KeyValuePrefs

expect object AppEnvironment {
    val filesDirectory: String
    val cacheDirectory: String
    val systemLanguageTag: String
    val systemLocaleTag: String
    val deviceModel: String
    val osVersion: String
    val appVersion: String
    val screenWidthDp: Int
    val screenHeightDp: Int
    val isTablet: Boolean
    val physicalMemoryBytes: Long

    fun toast(message: String)
    fun copyToClipboard(text: String)
    fun clipboardText(): String?
    fun openUrl(url: String): Boolean
    fun shareText(text: String)
    fun shareFile(path: String)
    fun exitApp()
    fun log(tag: String, message: String, cause: Throwable? = null)
    fun isReduceMotionEnabled(): Boolean
    fun setStatusBarDark(dark: Boolean)
    fun batteryLevelPercent(): Int?
    fun openAppSettings()
    fun notifyWidgets()
    fun freeDiskBytes(path: String): Long
    fun clockText(): String
    fun setImmersive(hideBars: Boolean, keepScreenOn: Boolean)
    fun setScreenBrightness(value: Float?)
}

/** Application context replacement used by the shared code (was android.content.Context). */
class AppContext {
    val filesDir: Path get() = AppEnvironment.filesDirectory.toPath()
    val cacheDir: Path get() = AppEnvironment.cacheDirectory.toPath()
    val applicationContext: AppContext get() = this
    val packageName: String get() = "com.jmcomiccu"

    private var stringLookup: ((Int, Array<out Any?>) -> String)? = null

    fun installStringLookup(lookup: (Int, Array<out Any?>) -> String) {
        stringLookup = lookup
    }

    fun getString(id: Int): String = stringLookup?.invoke(id, emptyArray()) ?: ""

    fun getString(id: Int, vararg args: Any?): String = stringLookup?.invoke(id, args) ?: ""

    fun preferences(name: String): KeyValuePrefs = createKeyValuePrefs(name)

    fun toast(text: String) = AppEnvironment.toast(text)

    fun copyToClipboard(text: String) = AppEnvironment.copyToClipboard(text)

    fun clipboardText(): String? = AppEnvironment.clipboardText()

    fun openUrl(url: String): Boolean = AppEnvironment.openUrl(url)

    fun shareText(text: String) = AppEnvironment.shareText(text)
}

val appContext = AppContext()

/** Presents the system photo picker and returns the picked image bytes, or null when cancelled. */
expect suspend fun pickImageBytes(): ByteArray?

/** Presents the system document picker for a JSON/text file and returns its bytes, or null. */
expect suspend fun pickDocumentBytes(): ByteArray?

/** Saves image bytes to the photo library. */
expect suspend fun saveImageToPhotos(bytes: ByteArray): Boolean
expect fun loadBundledResource(name: String, extension: String): ByteArray?
