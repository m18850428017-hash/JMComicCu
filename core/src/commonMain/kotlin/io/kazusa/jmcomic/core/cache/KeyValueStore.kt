package io.kazusa.jmcomic.core.cache

import com.jmcomiccu.platform.SyncMap
import com.jmcomiccu.platform.SyncSet

interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}

class InMemoryKeyValueStore(
    initialValues: Map<String, String> = emptyMap()
) : KeyValueStore {
    private val values = SyncMap(initialValues)

    override fun getString(key: String): String? = values[key]

    override fun putString(key: String, value: String?) {
        if (value == null) {
            values.remove(key)
        } else {
            values[key] = value
        }
    }
}
