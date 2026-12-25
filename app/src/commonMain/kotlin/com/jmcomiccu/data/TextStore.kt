package com.jmcomiccu.data

import com.jmcomiccu.platform.AppContext
import io.kazusa.jmcomic.core.platform.deleteQuietly
import io.kazusa.jmcomic.core.platform.readTextOrNull
import io.kazusa.jmcomic.core.platform.writeTextAtomic
import okio.Path

/** One stored text value. */
interface TextStore {
    fun read(): String?

    /** Stores [value]; null removes it. */
    fun write(value: String?)
}

/** [TextStore] kept under [key] in the preferences file [file]. */
class SharedPreferencesTextStore(context: AppContext, file: String, private val key: String) : TextStore {
    private val preferences = context.applicationContext.preferences(file)

    override fun read(): String? = preferences.getString(key)

    override fun write(value: String?) {
        if (value == null) preferences.remove(key) else preferences.putString(key, value)
    }
}

/** [TextStore] held in memory. */
class MemoryTextStore(private var value: String? = null) : TextStore {
    override fun read(): String? = value

    override fun write(value: String?) {
        this.value = value
    }
}

/** [TextStore] kept in [file]; writes go through a temporary file. */
class FileTextStore(private val file: Path) : TextStore {
    override fun read(): String? = file.readTextOrNull()

    override fun write(value: String?) {
        if (value == null) {
            file.deleteQuietly()
            return
        }
        file.writeTextAtomic(value)
    }
}
