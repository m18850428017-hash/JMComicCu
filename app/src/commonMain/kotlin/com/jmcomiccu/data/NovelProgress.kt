package com.jmcomiccu.data

import com.jmcomiccu.platform.platformSync

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Last read position of one novel. */
@Immutable
@Serializable
data class NovelPosition(
    val novelId: String,
    val chapterId: String,
    /** Zero-based paragraph index. */
    val paragraph: Int = 0,
)

/** Novel reading positions on this device, newest first. */
class NovelProgressRepository(private val store: TextStore, private val limit: Int = DefaultLimit) {
    private val mutable = MutableStateFlow(decode(store.read()))

    val positions: StateFlow<List<NovelPosition>> = mutable.asStateFlow()

    /** Last position in [novelId], if any. */
    fun position(novelId: String): NovelPosition? = mutable.value.firstOrNull { it.novelId == novelId }

    /** Stores [position] as the newest entry of its novel. */
    fun record(position: NovelPosition) {
        platformSync(this) {
            if (mutable.value.firstOrNull() == position) return@platformSync
            val next = (listOf(position) + mutable.value.filterNot { it.novelId == position.novelId }).take(limit)
            mutable.value = next
            store.write(Json.encodeToString(Serializer, next))
        }
    }

    private fun decode(text: String?): List<NovelPosition> =
        text?.let { runCatching { Json.decodeFromString(Serializer, it) }.getOrNull() }.orEmpty()

    private companion object {
        const val DefaultLimit = 200
        val Serializer = ListSerializer(NovelPosition.serializer())
    }
}
