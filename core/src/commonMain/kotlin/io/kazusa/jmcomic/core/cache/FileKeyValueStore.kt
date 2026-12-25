package io.kazusa.jmcomic.core.cache

import com.jmcomiccu.platform.platformSync
import io.kazusa.jmcomic.core.platform.readTextOrNull
import io.kazusa.jmcomic.core.platform.writeTextAtomic
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.Path

class FileKeyValueStore(
    private val file: Path
) : KeyValueStore {
    private val lock = Any()

    override fun getString(key: String): String? = platformSync(lock) {
        load()[key]
    }

    override fun putString(key: String, value: String?) {
        platformSync(lock) {
            val values = load().toMutableMap()
            if (value == null) values.remove(key) else values[key] = value
            save(values)
        }
    }

    private fun load(): Map<String, String> {
        val text = file.readTextOrNull() ?: return emptyMap()
        return runCatching { Json.decodeFromString<Map<String, String>>(text) }.getOrDefault(emptyMap())
    }

    private fun save(values: Map<String, String>) {
        file.writeTextAtomic(Json.encodeToString(values))
    }
}
