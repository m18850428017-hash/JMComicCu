package io.kazusa.jmcomic.core.api

import io.kazusa.jmcomic.core.network.ApiRequestBuilder
import io.kazusa.jmcomic.core.network.JmxApiClient
import io.kazusa.jmcomic.core.network.apiRequest
import io.kazusa.jmcomic.core.protocol.ApiRoute
import io.kazusa.jmcomic.core.result.JmxError
import io.kazusa.jmcomic.core.result.JmxResult
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 站内通知的一条。 */
data class NotificationItem(
    val id: String,
    val type: String?,
    val title: String?,
    val content: String?,
    val date: String?,
    val read: Boolean,
    val albumId: String?,
    val raw: Map<String, Any?>
)

/** 一页站内通知。 */
data class NotificationPage(
    val total: Int?,
    val items: List<NotificationItem>,
    val raw: Map<String, Any?>
)

/** 收藏夹增删改、标签收藏、站内通知与补签。 */
class CommunityApi(
    private val apiClient: JmxApiClient
) {
    /** 新建收藏夹。 */
    suspend fun addFavoriteFolder(name: String): JmxResult<ActionResult> {
        if (name.isBlank()) return JmxResult.Failure(JmxError.Schema("资料夹名称为空", field = "folder_name"))
        return confirmed(ApiRoute.FavoriteFolderAction) {
            form("type", "add")
            form("folder_name", name.trim())
        }
    }

    /** 重命名收藏夹。 */
    suspend fun renameFavoriteFolder(folderId: String, name: String): JmxResult<ActionResult> {
        if (folderId.isBlank()) return JmxResult.Failure(JmxError.Schema("资料夹编号为空", field = "folder_id"))
        if (name.isBlank()) return JmxResult.Failure(JmxError.Schema("资料夹名称为空", field = "folder_name"))
        return confirmed(ApiRoute.FavoriteFolderAction) {
            form("type", "edit")
            form("folder_id", folderId)
            form("folder_name", name.trim())
        }
    }

    /** 删除收藏夹。 */
    suspend fun deleteFavoriteFolder(folderId: String): JmxResult<ActionResult> {
        if (folderId.isBlank()) return JmxResult.Failure(JmxError.Schema("资料夹编号为空", field = "folder_id"))
        return confirmed(ApiRoute.FavoriteFolderAction) {
            form("type", "del")
            form("folder_id", folderId)
        }
    }

    /** 收藏的标签。 */
    suspend fun tagFavorites(): JmxResult<List<String>> {
        val data = when (val result = apiClient.requestJson(apiRequest(ApiRoute.TagsFavorite) {})) {
            is JmxResult.Success -> result.value
            is JmxResult.Failure -> return result
        }
        val list = when (data) {
            is JsonArray -> data
            is JsonObject -> data["list"] as? JsonArray ?: data["tags"] as? JsonArray ?: JsonArray(emptyList())
            else -> return JmxResult.Failure(JmxError.Schema("tags_favorite data 不是对象"))
        }
        return JmxResult.Success(list.mapNotNull { it.tagName() }.distinct())
    }

    /** 收藏或取消收藏 [tags]。 */
    suspend fun updateTagFavorites(tags: List<String>, add: Boolean): JmxResult<ActionResult> {
        val clean = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return JmxResult.Failure(JmxError.Schema("标签为空", field = "tags"))
        return confirmed(ApiRoute.TagsFavoriteUpdate) {
            form("type", if (add) "add" else "remove")
            form("tags", clean.joinToString(","))
        }
    }

    /** 一页站内通知；[type] 为 all、comic_follow 或 site_notice。 */
    suspend fun notifications(type: String = "all", page: Int = 1): JmxResult<NotificationPage> {
        val data = when (
            val result = apiClient.requestJson(
                apiRequest(ApiRoute.Notifications) {
                    query("type", type)
                    queryAtLeast("page", page, minimum = 1)
                }
            )
        ) {
            is JmxResult.Success -> result.value
            is JmxResult.Failure -> return result
        }
        val root = data.asObjectOrNull()
        val list = when {
            data is JsonArray -> data.asObjectListOrEmpty()
            root != null -> listOf("list", "content", "data").firstNotNullOfOrNull { key -> root[key] as? JsonArray }
                ?.asObjectListOrEmpty()
                .orEmpty()
            else -> return JmxResult.Failure(JmxError.Schema("notifications data 不是对象"))
        }
        return JmxResult.Success(
            NotificationPage(
                total = root?.intOrNull("total", "count"),
                items = list.mapNotNull { it.toNotification() },
                raw = root?.toRawMap() ?: emptyMap()
            )
        )
    }

    /** 标记通知为已读或未读。 */
    suspend fun markNotification(id: String, read: Boolean): JmxResult<ActionResult> {
        if (id.isBlank()) return JmxResult.Failure(JmxError.Schema("通知编号为空", field = "id"))
        return action(ApiRoute.NotificationsAction) {
            form("id", id)
            form("read", if (read) "1" else "0")
        }
    }

    /** 为 [date]（yyyy-MM-dd）补签。 */
    suspend fun makeUpCheckIn(userId: String, dailyId: String, date: String): JmxResult<ActionResult> {
        if (userId.isBlank()) return JmxResult.Failure(JmxError.Schema("userId is blank", field = "userId"))
        if (dailyId.isBlank()) return JmxResult.Failure(JmxError.Schema("dailyId is blank", field = "dailyId"))
        if (!date.matches(DateFormat)) return JmxResult.Failure(JmxError.Schema("日期格式无效", field = "date"))
        return action(ApiRoute.DailyCheck) {
            form("user_id", userId)
            form("daily_id", dailyId)
            form("date", date)
        }
    }

    private suspend fun confirmed(route: ApiRoute, form: ApiRequestBuilder.() -> Unit): JmxResult<ActionResult> =
        when (val result = action(route, form)) {
            is JmxResult.Failure -> result
            is JmxResult.Success -> result.value.requireFavoriteSuccess()
        }

    private suspend fun action(route: ApiRoute, form: ApiRequestBuilder.() -> Unit): JmxResult<ActionResult> {
        val data = when (val result = apiClient.requestJson(apiRequest(route) { form() })) {
            is JmxResult.Success -> result.value
            is JmxResult.Failure -> return result
        }
        val root = data.asObjectOrNull()
            ?: return JmxResult.Failure(JmxError.Schema("${route.path} data 不是对象"))
        return JmxResult.Success(root.toActionResult())
    }

    private companion object {
        val DateFormat = Regex("""\d{4}-\d{2}-\d{2}""")
    }
}

private fun JsonElement.tagName(): String? = when (this) {
    is JsonObject -> stringOrNull("tag", "name", "title")
    is JsonPrimitive -> if (this == JsonNull) null else content
    else -> null
}?.trim()?.ifEmpty { null }

private fun JsonObject.toNotification(): NotificationItem? {
    val id = stringOrNull("id", "nid")?.trim()?.ifEmpty { null } ?: return null
    val readValue = get("read")
    val read = when {
        readValue is JsonPrimitive && readValue != JsonNull ->
            readValue.content == "1" || readValue.content.equals("true", ignoreCase = true)
        else -> false
    }
    return NotificationItem(
        id = id,
        type = stringOrNull("type"),
        title = stringOrNull("title", "name"),
        content = stringOrNull("content", "msg", "message"),
        date = stringOrNull("date", "created_at", "addtime", "time"),
        read = read,
        albumId = stringOrNull("aid", "album_id", "photo_id")?.trim()?.ifEmpty { null },
        raw = toRawMap()
    )
}
