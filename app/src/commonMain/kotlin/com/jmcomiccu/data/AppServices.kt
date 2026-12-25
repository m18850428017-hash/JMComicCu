package com.jmcomiccu.data

import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.AppEnvironment
import com.jmcomiccu.platform.appContext
import com.zeroui.kit.AppLanguage
import com.zeroui.kit.LanguageState
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.platform.deleteQuietly
import io.kazusa.jmcomic.core.platform.ensureDirectory
import io.kazusa.jmcomic.core.platform.existsFile
import io.kazusa.jmcomic.core.platform.lastModifiedMillisOrZero
import io.kazusa.jmcomic.core.platform.listChildren
import io.kazusa.jmcomic.core.platform.readTextOrNull
import io.kazusa.jmcomic.core.platform.writeText
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import okio.Path

/** Applies the language setting: 0 system, 1 Simplified Chinese, 2 English, 3 Russian. */
object LocaleHelper {
    fun localeFor(language: Int): String? = when (language) {
        1 -> "zh"
        2 -> "en"
        3 -> "ru"
        else -> null
    }

    /** Applies the signed-in language to the shared string tables. */
    fun apply(language: Int) {
        val tag = localeFor(language) ?: AppEnvironment.systemLanguageTag
        LanguageState.current = when {
            tag.startsWith("zh", ignoreCase = true) -> AppLanguage.Zh
            tag.startsWith("ru", ignoreCase = true) -> AppLanguage.Ru
            else -> AppLanguage.En
        }
    }
}

/** Launcher icon visibility: iOS has no activity-alias, so the icon is always shown. */
object LauncherIcon {
    fun isVisible(context: AppContext): Boolean = true

    fun setVisible(context: AppContext, visible: Boolean) = Unit
}

/** Writes uncaught exceptions to the app log directory. */
object CrashLogger {
    private const val Directory = "logs"
    private const val MaxFiles = 5

    private var enabled = true

    /** Installs the uncaught exception handler hook. */
    fun install(context: AppContext, enabled: Boolean) {
        appContextRef = context
        this.enabled = enabled
    }

    private var appContextRef: AppContext? = appContext

    /** Turns logging on or off. */
    fun setEnabled(value: Boolean) {
        enabled = value
    }

    /** Writes a crash log; can also be called from the platform crash bridge. */
    fun logThrowable(throwable: Throwable, threadName: String) {
        if (enabled) runCatching { write(throwable, threadName) }
    }

    private fun logDir(): Path? {
        val context = appContextRef ?: return null
        val dir = context.filesDir.child(Directory)
        dir.ensureDirectory()
        return dir
    }

    private fun write(throwable: Throwable, threadName: String) {
        val dir = logDir() ?: return
        pruneOld(dir)
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val time = buildString {
            append(now.year.toString().padStart(4, '0')).append('-')
            append(now.monthNumber.toString().padStart(2, '0')).append('-')
            append(now.dayOfMonth.toString().padStart(2, '0')).append('_')
            append(now.hour.toString().padStart(2, '0')).append('-')
            append(now.minute.toString().padStart(2, '0')).append('-')
            append(now.second.toString().padStart(2, '0'))
        }
        val stack = buildString {
            appendLine("Time: $time")
            appendLine("Thread: $threadName")
            appendLine("Device: ${AppEnvironment.deviceModel}")
            appendLine("OS: iOS ${AppEnvironment.osVersion}")
            appendLine(throwable.stackTraceToString())
        }
        runCatching { dir.child("crash_$time.log").writeText(stack) }
    }

    private fun pruneOld(dir: Path) {
        val files = dir.listChildren().filter { it.name.startsWith("crash_") && it.existsFile() }
        if (files.size < MaxFiles) return
        files.sortedBy { it.lastModifiedMillisOrZero() }.dropLast(MaxFiles - 1).forEach { it.deleteQuietly() }
    }
}
