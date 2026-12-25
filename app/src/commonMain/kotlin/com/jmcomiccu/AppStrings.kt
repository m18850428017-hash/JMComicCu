package com.jmcomiccu

import com.zeroui.kit.AppLanguage
import com.zeroui.kit.formatTemplate

/** Resolves app string ids (see [R.string]) from the generated resource tables. */
object AppStrings {
    fun resolve(id: Int, language: AppLanguage, args: Array<out Any?>): String? {
        val table = GeneratedStringsApp
        val offset = id - table.START_ID
        if (offset !in 0 until table.EN.size) return null
        val values = when (language) {
            AppLanguage.En -> table.EN
            AppLanguage.Zh -> table.ZH
            AppLanguage.Ru -> table.RU
        }
        val template = values.getOrNull(offset) ?: table.EN.getOrNull(offset) ?: return null
        return formatTemplate(template, args)
    }
}
