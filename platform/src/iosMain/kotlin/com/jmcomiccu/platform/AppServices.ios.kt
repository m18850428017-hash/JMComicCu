package com.jmcomiccu.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.Foundation.*
import platform.UIKit.*
import platform.CoreGraphics.CGRectMake

private val defaults: NSUserDefaults get() = NSUserDefaults.standardUserDefaults

actual fun createWidgetPrefs(): KeyValuePrefs {
    val suite = NSUserDefaults(suiteName = "group.com.jmcomiccu")
    return object : KeyValuePrefs {
        override fun getString(key: String): String? = suite.stringForKey(key)
        override fun putString(key: String, value: String?) {
            if (value == null) suite.removeObjectForKey(key) else suite.setObject(value, forKey = key)
            suite.synchronize()
        }
        override fun remove(key: String) { suite.removeObjectForKey(key); suite.synchronize() }
        override fun clear() = Unit
    }
}

actual fun createKeyValuePrefs(name: String): KeyValuePrefs = object : KeyValuePrefs {
    private fun fullKey(key: String) = "$name.$key"
    override fun getString(key: String): String? = defaults.stringForKey(fullKey(key))
    override fun putString(key: String, value: String?) {
        if (value == null) defaults.removeObjectForKey(fullKey(key))
        else defaults.setObject(value, forKey = fullKey(key))
    }
    override fun remove(key: String) { defaults.removeObjectForKey(fullKey(key)) }
    override fun clear() {
        val domain = defaults.persistentDomainForName(NSBundle.mainBundle.bundleIdentifier ?: "") ?: return
        domain.keys.forEach { rawKey ->
            val storedKey = rawKey as? String ?: return@forEach
            if (storedKey.startsWith("$name.")) defaults.removeObjectForKey(storedKey)
        }
        defaults.synchronize()
    }
}

@OptIn(ExperimentalForeignApi::class)
actual object AppEnvironment {
    private fun searchPath(directory: NSSearchPathDirectory): String {
        val paths = NSSearchPathForDirectoriesInDomains(directory, NSUserDomainMask, true)
        val base = (paths.firstOrNull() as? String) ?: return ""
        NSFileManager.defaultManager.createDirectoryAtPath(base, withIntermediateDirectories = true, attributes = null, error = null)
        return base
    }

    override val filesDirectory: String by lazy { searchPath(NSApplicationSupportDirectory) }
    override val cacheDirectory: String by lazy { searchPath(NSCachesDirectory) }
    override val systemLanguageTag: String get() = (NSLocale.preferredLanguages.firstOrNull() as? String) ?: "en"
    override val systemLocaleTag: String get() = NSLocale.currentLocale.localeIdentifier
    override val deviceModel: String get() = platform.UIKit.UIDevice.currentDevice.model
    override val osVersion: String get() = platform.UIKit.UIDevice.currentDevice.systemVersion
    override val appVersion: String
        get() = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String) ?: "0.1.4"
    override val screenWidthDp: Int
        get() = platform.UIKit.UIScreen.mainScreen.bounds.useContents { size.width }.toInt()
    override val screenHeightDp: Int
        get() = platform.UIKit.UIScreen.mainScreen.bounds.useContents { size.height }.toInt()
    override val isTablet: Boolean get() = platform.UIKit.UIDevice.currentDevice.userInterfaceIdiom == platform.UIKit.UIUserInterfaceIdiomPad
    override val physicalMemoryBytes: Long get() = platform.Foundation.NSProcessInfo.processInfo.physicalMemory.toLong()

    override fun toast(message: String) {
        Dispatch.main {
            val window = activeWindow() ?: return@main
            val label = platform.UIKit.UILabel()
            label.text = message
            label.textColor = platform.UIKit.UIColor.whiteColor
            label.backgroundColor = platform.UIKit.UIColor.blackColor.colorWithAlphaComponent(0.82)
            label.textAlignment = platform.UIKit.NSTextAlignmentCenter
            label.numberOfLines = 0
            label.font = platform.UIKit.UIFont.systemFontOfSize(14.0)
            label.layer.cornerRadius = 12.0
            label.layer.masksToBounds = true
            val bounds = window.bounds.useContents { size }
            val w = minOf(bounds.width - 64.0, 320.0)
            val h = 48.0
            label.frame = platform.CoreGraphics.CGRectMake((bounds.width - w) / 2.0, bounds.height - h - 80.0, w, h)
            window.addSubview(label)
            label.alpha = 0.0
            platform.UIKit.UIView.animateWithDuration(0.2, animations = { label.alpha = 1.0 })
            Dispatch.after(1.6) {
                platform.UIKit.UIView.animateWithDuration(0.25, animations = { label.alpha = 0.0 }, completion = { label.removeFromSuperview() })
            }
        }
    }

    override fun copyToClipboard(text: String) {
        platform.UIKit.UIPasteboard.generalPasteboard.string = text
    }

    override fun clipboardText(): String? = platform.UIKit.UIPasteboard.generalPasteboard.string

    override fun openUrl(url: String): Boolean {
        val nsUrl = NSURL(string = url) ?: return false
        val app = platform.UIKit.UIApplication.sharedApplication
        if (!app.canOpenURL(nsUrl)) return false
        app.openURL(nsUrl)
        return true
    }

    override fun shareText(text: String) {
        Dispatch.main {
            val root = activeViewController() ?: return@main
            val items = listOf<Any?>(text)
            val controller = platform.UIKit.UIActivityViewController(activityItems = items, applicationActivities = null)
            controller.popoverPresentationController?.let { popover ->
                popover.sourceView = root.view
                popover.sourceRect = root.view.bounds
            }
            root.presentViewController(controller, animated = true, completion = null)
        }
    }

    override fun shareFile(path: String) {
        Dispatch.main {
            val root = activeViewController() ?: return@main
            val url = NSURL.fileURLWithPath(path)
            val controller = platform.UIKit.UIActivityViewController(activityItems = listOf<Any?>(url), applicationActivities = null)
            controller.popoverPresentationController?.let { popover ->
                popover.sourceView = root.view
                popover.sourceRect = root.view.bounds
            }
            root.presentViewController(controller, animated = true, completion = null)
        }
    }

    override fun exitApp() {
        platform.posix.exit(0)
    }

    override fun log(tag: String, message: String, cause: Throwable?) {
        NSLog("[$tag] $message ${cause?.toString() ?: ""}")
    }

    override fun isReduceMotionEnabled(): Boolean = platform.UIKit.UIAccessibilityIsReduceMotionEnabled()

    override fun setStatusBarDark(dark: Boolean) {
        Dispatch.main {
            val window = activeWindow() ?: return@main
            window.overrideUserInterfaceStyle = if (dark) {
                platform.UIKit.UIUserInterfaceStyleDark
            } else {
                platform.UIKit.UIUserInterfaceStyleLight
            }
        }
    }

    override fun batteryLevelPercent(): Int? {
        val device = platform.UIKit.UIDevice.currentDevice
        device.batteryMonitoringEnabled = true
        val level = device.batteryLevel
        return if (level < 0.0) null else (level * 100.0).toInt()
    }

    override fun openAppSettings() {
        val url = platform.UIKit.UIApplicationOpenSettingsURLString
        val nsUrl = NSURL(string = url) ?: return
        platform.UIKit.UIApplication.sharedApplication.openURL(nsUrl)
    }

    override fun notifyWidgets() {
        // WidgetKit reload is triggered from the native widget bridge when the app group is available.
        platform.Foundation.NSNotificationCenter.defaultCenter.postNotificationName("JMComicCuShelfChanged", null)
    }

    override fun clockText(): String {
        val formatter = platform.Foundation.NSDateFormatter().apply {
            dateStyle = platform.Foundation.NSDateFormatterNoStyle
            timeStyle = platform.Foundation.NSDateFormatterShortStyle
        }
        return formatter.stringFromDate(platform.Foundation.NSDate())
    }

    private var originalBrightness: Double? = null

    override fun setImmersive(hideBars: Boolean, keepScreenOn: Boolean) {
        Dispatch.main {
            val app = platform.UIKit.UIApplication.sharedApplication
            app.idleTimerDisabled = keepScreenOn
            app.setStatusBarHidden(hideBars, withAnimation = true)
        }
    }

    override fun setScreenBrightness(value: Float?) {
        Dispatch.main {
            val screen = platform.UIKit.UIScreen.mainScreen
            if (value == null) {
                originalBrightness?.let { screen.brightness = it }
            } else {
                if (originalBrightness == null) originalBrightness = screen.brightness
                screen.brightness = value.toDouble().coerceIn(0.0, 1.0)
            }
        }
    }

    override fun freeDiskBytes(path: String): Long {
        val attributes = NSFileManager.defaultManager.attributesOfFileSystemForPath(path, error = null) ?: return 0L
        val value = (attributes[NSFileSystemFreeSize] as? Map<*, *>)?.get("NSFileSystemFreeSize") ?: attributes[NSFileSystemFreeSize]
        return (value as? NSNumber)?.longLongValue ?: 0L
    }
}

private fun activeWindow(): UIWindow? =
    platform.UIKit.UIApplication.sharedApplication.windows.firstOrNull { (it as? UIWindow)?.isKeyWindow() == true } as? UIWindow
        ?: platform.UIKit.UIApplication.sharedApplication.windows.firstOrNull() as? UIWindow

private fun activeViewController(): platform.UIKit.UIViewController? {
    var controller = activeWindow()?.rootViewController
    while (controller?.presentedViewController != null) controller = controller.presentedViewController
    return controller
}

object Dispatch {
    fun main(block: () -> Unit) {
        if (platform.Foundation.NSThread.isMainThread) block() else {
            platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { block() }
        }
    }

    fun after(seconds: Double, block: () -> Unit) {
        val nanos = (seconds * 1_000_000_000.0).toLong()
        platform.darwin.dispatch_after(platform.darwin.dispatch_time(platform.darwin.DISPATCH_TIME_NOW, nanos), platform.darwin.dispatch_get_main_queue()) { block() }
    }
}

// Pickers are implemented with UIKit in PickerBridge.ios.kt; these wrappers keep the
// common API stable while that bridge is wired up.
suspend fun pickImageBytesStub(): ByteArray? = null
