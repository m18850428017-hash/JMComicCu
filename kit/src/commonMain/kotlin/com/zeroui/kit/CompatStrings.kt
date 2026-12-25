package com.zeroui.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/** Languages bundled in the Android resources (English is the fallback). */
enum class AppLanguage(val code: String) {
    En("en"),
    Zh("zh"),
    Ru("ru"),
}

/** Current UI language. Read by [androidx.compose.ui.res.stringResource] so text recomposes on change. */
object LanguageState {
    var current: AppLanguage by mutableStateOf(AppLanguage.En)

    fun fromSetting(setting: Int, systemTag: String = "en"): AppLanguage = when (setting) {
        1 -> AppLanguage.Zh
        2 -> AppLanguage.En
        3 -> AppLanguage.Ru
        else -> when {
            systemTag.startsWith("zh", ignoreCase = true) -> AppLanguage.Zh
            systemTag.startsWith("ru", ignoreCase = true) -> AppLanguage.Ru
            else -> AppLanguage.En
        }
    }
}

/** Resolves string ids from kit and from the app module (registered once at startup). */
object StringRegistry {
    private var appProvider: ((Int, AppLanguage, Array<out Any?>) -> String?)? = null

    fun registerAppStrings(provider: (Int, AppLanguage, Array<out Any?>) -> String?) {
        appProvider = provider
    }

    fun resolve(id: Int, language: AppLanguage, args: Array<out Any?>): String? {
        GeneratedStringsKit.let { table ->
            val offset = id - table.START_ID
            if (offset in 0 until table.EN.size) {
                val values = when (language) {
                    AppLanguage.En -> table.EN
                    AppLanguage.Zh -> table.ZH
                    AppLanguage.Ru -> table.RU
                }
                val template = values.getOrNull(offset) ?: table.EN.getOrNull(offset) ?: return null
                return formatTemplate(template, args)
            }
        }
        return appProvider?.invoke(id, language, args)
    }
}

fun formatTemplate(template: String, args: Array<out Any?>): String {
    if (args.isEmpty()) return template
    val out = StringBuilder(template.length + 16)
    var i = 0
    var nextArg = 0
    while (i < template.length) {
        val c = template[i]
        if (c != '%' || i + 1 >= template.length) {
            out.append(c); i++; continue
        }
        if (template[i + 1] == '%') {
            out.append('%'); i += 2; continue
        }
        var j = i + 1
        val startDigits = j
        while (j < template.length && template[j].isDigit()) j++
        var explicitIndex: Int? = null
        if (j > startDigits && j < template.length && template[j] == '$') {
            explicitIndex = template.substring(startDigits, j).toIntOrNull()
            j++
        } else {
            j = startDigits
        }
        var precision: Int? = null
        while (j < template.length && (template[j] == '-' || template[j] == '+' || template[j] == ' ' || template[j] == '0' || template[j] == '#')) j++
        if (j < template.length && template[j] == '.') {
            j++
            val ps = j
            while (j < template.length && template[j].isDigit()) j++
            precision = template.substring(ps, j).toIntOrNull()
        } else if (j < template.length && template[j].isDigit()) {
            while (j < template.length && template[j].isDigit()) j++
        }
        if (j >= template.length) {
            out.append(template.substring(i)); break
        }
        val conv = template[j]
        val argIndex = (explicitIndex?.minus(1)) ?: nextArg++
        val value = args.getOrNull(argIndex)
        when (conv) {
            's' -> out.append(value?.toString() ?: "null")
            'd' -> out.append((value as? Number)?.toLong()?.toString() ?: value?.toString() ?: "0")
            'f' -> {
                val d = (value as? Number)?.toDouble() ?: 0.0
                out.append(formatFloat(d, precision ?: 6))
            }
            else -> { out.append(template.substring(i, j + 1)); i = j + 1; continue }
        }
        i = j + 1
    }
    return out.toString()
}

private fun formatFloat(value: Double, precision: Int): String {
    if (precision <= 0) return value.roundToInt().toString()
    val factor = when (precision) {
        1 -> 10.0
        2 -> 100.0
        3 -> 1000.0
        else -> 10.0
    }
    val rounded = (value * factor).roundToInt() / factor
    val text = rounded.toString()
    val dot = text.indexOf('.')
    val decimals = if (dot < 0) 0 else text.length - dot - 1
    if (dot < 0) return text + "." + "0".repeat(precision)
    if (decimals >= precision) return text.substring(0, dot + 1 + precision)
    return text + "0".repeat(precision - decimals)
}
