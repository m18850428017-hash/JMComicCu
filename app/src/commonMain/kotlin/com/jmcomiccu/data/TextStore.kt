package com.jmcomiccu.data

import android.content.Context
import androidx.core.content.edit
import java.io.File

/** One stored text value. */
interface TextStore {
    fun read(): String?

    /** Stores [value]; null removes it. */
    fun write(value: String?)
}

/** [TextStore] kept under [key] in the shared preferences file [file]. */
class SharedPreferencesTextStore(context: Context, file: String, private val key: String) : TextStore {
    private val preferences = context.applicationContext.getSharedPreferences(file, Context.MODE_PRIVATE)

    override fun read(): String? = preferences.getString(key, null)

    override fun write(value: String?) {
        preferences.edit { if (value == null) remove(key) else putString(key, value) }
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
class FileTextStore(private val file: File) : TextStore {
    override fun read(): String? = runCatching { file.takeIf { it.isFile }?.readText() }.getOrNull()

    override fun write(value: String?) {
        if (value == null) {
            file.delete()
            return
        }
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(value)
        if (!temp.renameTo(file)) {
            file.writeText(value)
            temp.delete()
        }
    }
}
