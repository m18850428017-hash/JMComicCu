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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** One album followed for serial updates. */
data class TrackedAlbum(val id: String, val name: String?, val image: String?, val updatedAt: Long?)

/** One page of followed albums. */
data class TrackedPage(val total: Int?, val items: List<TrackedAlbum>)

/** Unread notification counts. */
data class UnreadCounts(val follow: Int, val site: Int)

/** One tag of the tag block setting. */
data class BlockTag(val tag: String, val blocked: Boolean)

/** Tag block setting of the account. */
data class TagBlockSetting(
    val tags: List<BlockTag>,
    val editable: Boolean,
    val unlocked: Boolean,
    val level: Int?,
    val lockReason: String?,
    val nextEditableAt: String?,
    val raw: Map<String, Any?>
)

/** One creator. */
data class CreatorAuthor(
    val id: String,
    val name: String?,
    val avatar: String?,
    val background: String?,
    val updated: String?
)

/** One creator work. */
data class CreatorWork(
    val id: String,
    val title: String?,
    val image: String?,
    val author: String?,
    val raw: Map<String, Any?>
)

/** Paged creator list or work list. */
data class CreatorPage<T>(val total: Int?, val items: List<T>)

/** Work information with its related works. */
data class CreatorWorkInfo(val id: String, val title: String?, val related: List<CreatorWork>, val raw: Map<String, Any?>)

/** Content of a creator work. */
data class CreatorWorkContent(val content: String?, val images: List<String>)

/** One novel in a list. */
data class NovelSummary(
    val id: String,
    val name: String?,
    val author: String?,
    val image: String?,
    val lastChapter: String?
)

/** Paged novels. */
data class NovelPage(val total: Int?, val items: List<NovelSummary>)

/** One chapter of a novel. */
data class NovelChapterRef(val id: String, val title: String?, val sort: Int?, val isNew: Boolean)

/** Novel details with chapters. */
data class NovelDetail(
    val id: String,
    val name: String?,
    val author: String?,
    val image: String?,
    val description: String?,
    val tags: List<String>,
    val views: Int?,
    val likes: Int?,
    val updated: String?,
    val serialStatus: String?,
    val chapters: List<NovelChapterRef>,
    val related: List<NovelSummary>
)

/** Text of a novel chapter. */
data class NovelChapterText(val name: String?, val content: String, val related: List<NovelSummary>)

/** One article in a list. */
data class BlogSummary(
    val id: String,
    val title: String?,
    val image: String?,
    val date: String?,
    val author: String?
)

/** Paged articles. */
data class BlogPage(val total: Int?, val items: List<BlogSummary>)

/** Article details. */
data class BlogDetail(
    val id: String,
    val title: String?,
    val content: String,
    val tags: List<String>,
    val likes: Int?,
    val liked: Boolean,
    val relatedAlbums: List<AlbumSummary>,
    val relatedBlogs: List<BlogSummary>
)

/** One task, title or badge. */
data class TaskItem(val id: String, val name: String?, val content: String?, val done: Boolean)

/** Tasks of one type with the server message. */
data class TaskPage(val items: List<TaskItem>, val message: String?)

/** One month of the check-in history. */
data class DailyEvent(val id: String, val month: String?, val image: String?)

/** Packaged download of an album. */
data class AlbumArchive(val url: String?, val size: String?, val title: String?, val status: String?)

/** Serial tracking, catalog extras, novels, articles, creators, tasks and account tools. */
class ExploreApi(
    private val apiClient: JmxApiClient
) {
    /** Hot search tags. */
    suspend fun hotTags(): JmxResult<List<String>> = data(ApiRoute.HotTags) {}.map { element ->
        val list = element as? JsonArray ?: (element as? JsonObject)?.let { it["list"] as? JsonArray ?: it["tags"] as? JsonArray }
        list.orEmpty().mapNotNull { item ->
            when (item) {
                is JsonPrimitive -> item.takeUnless { it == JsonNull }?.content
                is JsonObject -> item.stringOrNull("tag", "name", "title")
                else -> null
            }?.trim()?.ifEmpty { null }
        }.distinct()
    }

    /** Newest albums. */
    suspend fun latest(page: Int): JmxResult<AlbumPage> = albums(ApiRoute.Latest) { queryAtLeast("page", page, 1) }

    /** Random recommended albums. */
    suspend fun randomRecommend(): JmxResult<AlbumPage> = albums(ApiRoute.RandomRecommend) {}

    /** Serial update schedule; [date] is 1 to 7 for Monday to Sunday and 0 for finished series. */
    suspend fun serialization(type: String, date: Int, page: Int): JmxResult<AlbumPage> = albums(ApiRoute.Serialization) {
        query("type", type)
        query("date", date)
        queryAtLeast("page", page, 1)
    }

    /** Followed albums. */
    suspend fun trackedAlbums(page: Int): JmxResult<TrackedPage> = objectData(ApiRoute.TrackingList) {
        form("page", page.coerceAtLeast(1).toString())
    }.map { root ->
        val items = listOf("item", "list", "content").firstNotNullOfOrNull { root[it] as? JsonArray }.asObjectListOrEmpty()
        TrackedPage(
            total = root.intOrNull("totalCnt", "total", "count"),
            items = items.mapNotNull { item ->
                val id = item.stringOrNull("id", "aid")?.trim()?.ifEmpty { null } ?: return@mapNotNull null
                TrackedAlbum(id, item.stringOrNull("name", "title"), item.stringOrNull("image", "cover"), item.stringOrNull("update_at")?.toLongOrNull())
            }
        )
    }

    /** Follows or unfollows the serial updates of [albumId]; returns the server message. */
    suspend fun toggleTracking(albumId: String): JmxResult<String> {
        if (albumId.isBlank()) return JmxResult.Failure(JmxError.Schema("albumId is blank", field = "id"))
        return data(ApiRoute.SerTrackingToggle) { form("id", albumId) }.map { it.message() }
    }

    /** Unread notification counts. */
    suspend fun unreadCounts(): JmxResult<UnreadCounts> = objectData(ApiRoute.NotificationsUnread) {}.map {
        UnreadCounts(follow = it.intOrNull("comic_follow") ?: 0, site = it.intOrNull("site_notice") ?: 0)
    }

    /** Deletes an own comment. */
    suspend fun deleteComment(commentId: String, albumId: String?): JmxResult<ActionResult> {
        if (commentId.isBlank()) return JmxResult.Failure(JmxError.Schema("commentId is blank", field = "comment_id"))
        return action(ApiRoute.CommentDelete) {
            form("comment_id", commentId)
            form("aid", albumId)
        }
    }

    /** Tag block setting with all blockable tags. */
    suspend fun tagBlock(): JmxResult<TagBlockSetting> = objectData(ApiRoute.TagBlock) { query("action", "form") }.map { root ->
        TagBlockSetting(
            tags = root["tag_list"].asObjectListOrEmpty().mapNotNull { item ->
                val tag = item.stringOrNull("tag", "name")?.trim()?.ifEmpty { null } ?: return@mapNotNull null
                BlockTag(tag, item.flag("blocked"))
            },
            editable = root.flag("editable"),
            unlocked = root.flag("unlocked", "level_ok"),
            level = root.intOrNull("level"),
            lockReason = root.stringOrNull("lock_reason")?.ifBlank { null },
            nextEditableAt = root.stringOrNull("next_editable_at")?.ifBlank { null },
            raw = root.toRawMap()
        )
    }

    /** Saves the blocked tags; returns the server message. */
    suspend fun saveTagBlock(tags: List<String>): JmxResult<String> {
        val body = buildJsonObject { putJsonArray("tags") { tags.distinct().forEach { add(JsonPrimitive(it)) } } }
        return data(ApiRoute.TagBlockSave) { jsonBody(body.toString()) }.map { it.message() }
    }

    /** Creators, optionally filtered by [query]. */
    suspend fun creators(page: Int, query: String): JmxResult<CreatorPage<CreatorAuthor>> = creatorData(ApiRoute.CreatorAuthor) {
        queryAtLeast("page", page, 1)
        query("search_query", query)
    }.map { root ->
        CreatorPage(root.intOrNull("total"), root.objectsAt("content", "list").mapNotNull { it.toCreatorAuthor() })
    }

    /** Creator works, optionally filtered by [query]. */
    suspend fun creatorWorks(page: Int, query: String): JmxResult<CreatorPage<CreatorWork>> = creatorData(ApiRoute.CreatorWork) {
        queryAtLeast("page", page, 1)
        query("search_value", query)
    }.map { root ->
        CreatorPage(root.intOrNull("total"), root.objectsAt("content", "list").mapNotNull { it.toCreatorWork() })
    }

    /** Works of one creator. */
    suspend fun authorWorks(authorId: String): JmxResult<List<CreatorWork>> = creatorData(ApiRoute.CreatorAuthorWork) {
        query("id", authorId)
    }.map { root -> root.objectsAt("content", "list", "works").mapNotNull { it.toCreatorWork() } }

    /** Work information with related works. */
    suspend fun creatorWorkInfo(workId: String): JmxResult<CreatorWorkInfo> = creatorData(ApiRoute.CreatorWorkInfo) {
        query("id", workId)
    }.map { root ->
        CreatorWorkInfo(
            id = root.stringOrNull("id") ?: workId,
            title = root.stringOrNull("work_title", "title", "name"),
            related = root["related_works"].asObjectListOrEmpty().mapNotNull { it.toCreatorWork() },
            raw = root.toRawMap()
        )
    }

    /** Text and images of a work. */
    suspend fun creatorWorkContent(workId: String): JmxResult<CreatorWorkContent> = creatorData(ApiRoute.CreatorWorkInfoDetail) {
        query("id", workId)
    }.map { root ->
        CreatorWorkContent(root.stringOrNull("content"), root.stringListOrEmpty("images"))
    }

    /** Novels in order [order]. */
    suspend fun novels(page: Int, order: String): JmxResult<NovelPage> = objectData(ApiRoute.Novels) {
        queryAtLeast("page", page, 1)
        query("o", order.ifBlank { null })
    }.map { it.toNovelPage() }

    /** Novels matching [query]. */
    suspend fun searchNovels(query: String, page: Int): JmxResult<NovelPage> = objectData(ApiRoute.NovelSearch) {
        query("search_query", query)
        queryAtLeast("page", page, 1)
    }.map { it.toNovelPage() }

    /** Novel details with chapters. */
    suspend fun novel(novelId: String): JmxResult<NovelDetail> = objectData(ApiRoute.Novel) { query("nid", novelId) }.map { root ->
        NovelDetail(
            id = root.stringOrNull("id") ?: novelId,
            name = root.stringOrNull("name", "title"),
            author = root.stringOrNull("author") ?: root.stringListOrEmpty("author").firstOrNull(),
            image = root.stringOrNull("image", "cover") ?: root.stringListOrEmpty("images").firstOrNull(),
            description = root.stringOrNull("description"),
            tags = root.stringListOrEmpty("tags"),
            views = root.intOrNull("total_views", "views"),
            likes = root.intOrNull("likes"),
            updated = root.stringOrNull("update_time", "addtime"),
            serialStatus = root.stringOrNull("serial_status"),
            chapters = root["series"].asObjectListOrEmpty().mapNotNull { item ->
                val id = item.stringOrNull("NCID", "ncid", "id")?.trim()?.ifEmpty { null } ?: return@mapNotNull null
                NovelChapterRef(id, item.stringOrNull("title", "name"), item.intOrNull("sort"), item.flag("new"))
            }.sortedBy { it.sort ?: Int.MAX_VALUE },
            related = root["related_list"].asObjectListOrEmpty().mapNotNull { it.toNovelSummary() }
        )
    }

    /** Text of chapter [chapterId]. */
    suspend fun novelChapter(chapterId: String): JmxResult<NovelChapterText> = objectData(ApiRoute.NovelChapters) {
        query("ncid", chapterId)
    }.map { root ->
        NovelChapterText(
            name = root.stringOrNull("name", "title"),
            content = root.stringOrNull("content").orEmpty(),
            related = root["related_list"].asObjectListOrEmpty().mapNotNull { it.toNovelSummary() }
        )
    }

    /** Favorite novels. */
    suspend fun novelFavorites(page: Int): JmxResult<NovelPage> = objectData(ApiRoute.NovelFavorites) {
        queryAtLeast("page", page, 1)
        query("folder_id", "0")
    }.map { it.toNovelPage() }

    /** Adds or removes [novelId] from the favorites; returns the server message. */
    suspend fun toggleNovelFavorite(novelId: String): JmxResult<ActionResult> = action(ApiRoute.NovelFavoriteAction) {
        form("nid", novelId)
    }

    /** Articles of [type]; an empty type lists all. */
    suspend fun blogs(page: Int, type: String): JmxResult<BlogPage> = objectData(ApiRoute.Blogs) {
        queryAtLeast("page", page, 1)
        query("blog_type", type.ifBlank { null })
    }.map { root ->
        BlogPage(root.intOrNull("count", "total"), root.objectsAt("list", "content").mapNotNull { it.toBlogSummary() })
    }

    /** Article details. */
    suspend fun blog(blogId: String): JmxResult<BlogDetail> = objectData(ApiRoute.Blog) { query("id", blogId) }.map { root ->
        val info = root["info"].asObjectOrNull() ?: root
        BlogDetail(
            id = info.stringOrNull("id") ?: blogId,
            title = info.stringOrNull("title", "name"),
            content = info.stringOrNull("content").orEmpty(),
            tags = info.stringListOrEmpty("tags"),
            likes = info.intOrNull("total_likes", "likes"),
            liked = info.flag("is_liked"),
            relatedAlbums = root["related_comics"].asObjectListOrEmpty().map { it.toAlbumSummary() }.filter { it.id.isNotBlank() },
            relatedBlogs = root["related_blogs"].asObjectListOrEmpty().mapNotNull { it.toBlogSummary() }
        )
    }

    /** Likes an article. */
    suspend fun likeBlog(blogId: String): JmxResult<ActionResult> = action(ApiRoute.Like) {
        form("id", blogId)
        form("like_type", "blog")
    }

    /** Creates an account; the server sends a confirmation code by mail. */
    suspend fun register(username: String, email: String, password: String, gender: String): JmxResult<ActionResult> =
        action(ApiRoute.Register) {
            form("username", username)
            form("email", email)
            form("password", password)
            form("password_confirm", password)
            form("gender", gender)
        }

    /** Confirms a new account with the mailed code. */
    suspend fun confirmRegister(username: String, code: String): JmxResult<ActionResult> = action(ApiRoute.RegisterConfirm) {
        form("username", username)
        form("numcode", code)
    }

    /** Sends a password reset mail. */
    suspend fun forgotPassword(email: String): JmxResult<ActionResult> = action(ApiRoute.Forgot) { form("email", email) }

    /** Tasks of [type]: title, badge, coin or exp. */
    suspend fun tasks(type: String): JmxResult<TaskPage> = objectData(ApiRoute.Tasks) { query("type", type) }.map { root ->
        TaskPage(
            items = root.objectsAt("list", "content").mapNotNull { item ->
                val id = item.stringOrNull("id", "task_id")?.trim()?.ifEmpty { null } ?: return@mapNotNull null
                TaskItem(id, item.stringOrNull("name", "title"), item.stringOrNull("content", "description"), item.flag("done"))
            },
            message = root.stringOrNull("msg")
        )
    }

    /** Wears the title or badge [taskId]. */
    suspend fun applyTask(type: String, userId: String, taskId: String): JmxResult<ActionResult> = action(ApiRoute.TasksAction) {
        form("type", type)
        form("uid", userId)
        form("task_id", taskId)
    }

    /** Years that have a check-in history. */
    suspend fun dailyYears(userId: String): JmxResult<List<String>> = data(ApiRoute.DailyList) { query("user_id", userId) }.map { element ->
        val list = element as? JsonArray ?: element.asObjectOrNull()?.let { it["list"] as? JsonArray }
        list.orEmpty().mapNotNull { item ->
            when (item) {
                is JsonPrimitive -> item.takeUnless { it == JsonNull }?.content
                is JsonObject -> item.stringOrNull("title", "year")
                else -> null
            }?.trim()?.ifEmpty { null }
        }.distinct()
    }

    /** Months of the check-in history in [year]. */
    suspend fun dailyEvents(year: String): JmxResult<List<DailyEvent>> = objectData(ApiRoute.DailyListFilter) {
        form("data", year)
    }.map { root ->
        root.objectsAt("list", "content").mapNotNull { item ->
            val id = item.stringOrNull("id")?.trim()?.ifEmpty { null } ?: return@mapNotNull null
            DailyEvent(id, item.stringOrNull("month"), item.stringOrNull("img", "image"))
        }
    }

    /** Packaged download of [albumId]. */
    suspend fun albumArchive(albumId: String): JmxResult<AlbumArchive> = objectData(ApiRoute.AlbumDownload) {
        pathSuffix(albumId)
    }.map { root ->
        AlbumArchive(
            url = root.stringOrNull("download_url", "url")?.ifBlank { null },
            size = root.stringOrNull("fileSize", "size"),
            title = root.stringOrNull("title", "name"),
            status = root.stringOrNull("status")
        )
    }

    private suspend fun data(route: ApiRoute, build: ApiRequestBuilder.() -> Unit): JmxResult<JsonElement> =
        apiClient.requestJson(apiRequest(route, build))

    private suspend fun objectData(route: ApiRoute, build: ApiRequestBuilder.() -> Unit): JmxResult<JsonObject> =
        when (val result = data(route, build)) {
            is JmxResult.Failure -> result
            is JmxResult.Success -> result.value.asObjectOrNull()?.let { JmxResult.Success(it) }
                ?: if (result.value is JsonArray) JmxResult.Success(JsonObject(mapOf("list" to result.value)))
                else JmxResult.Failure(JmxError.Schema("${route.path} data is not an object"))
        }

    /** Creator endpoints wrap their payload in a second `data` object. */
    private suspend fun creatorData(route: ApiRoute, build: ApiRequestBuilder.() -> Unit): JmxResult<JsonObject> =
        objectData(route, build).map { root -> root["data"].asObjectOrNull() ?: root }

    private suspend fun albums(route: ApiRoute, build: ApiRequestBuilder.() -> Unit): JmxResult<AlbumPage> =
        when (val result = data(route, build)) {
            is JmxResult.Failure -> result
            is JmxResult.Success -> result.value.toAlbumPageOrNull()?.let { page ->
                JmxResult.Success(page.copy(content = page.content.filter { it.id.isNotBlank() }))
            } ?: JmxResult.Failure(JmxError.Schema("${route.path} data is not a list"))
        }

    private suspend fun action(route: ApiRoute, build: ApiRequestBuilder.() -> Unit): JmxResult<ActionResult> =
        when (val result = data(route, build)) {
            is JmxResult.Failure -> if (result.error.isMissingData()) {
                JmxResult.Success(ActionResult(status = null, message = null, type = null, raw = emptyMap()))
            } else {
                result
            }
            is JmxResult.Success -> JmxResult.Success(
                result.value.asObjectOrNull()?.toActionResult()
                    ?: ActionResult(status = null, message = (result.value as? JsonPrimitive)?.content, type = null, raw = emptyMap())
            )
        }
}

private inline fun <T, R> JmxResult<T>.map(transform: (T) -> R): JmxResult<R> = when (this) {
    is JmxResult.Success -> JmxResult.Success(transform(value))
    is JmxResult.Failure -> this
}

/** True for a code 200 response without a usable `data` payload. */
private fun JmxError.isMissingData(): Boolean =
    this is JmxError.EmptyData || (this is JmxError.Schema && field == "data")

private fun JsonElement.message(): String = when (this) {
    is JsonPrimitive -> if (this == JsonNull) "" else content
    is JsonObject -> stringOrNull("msg", "message").orEmpty()
    else -> ""
}

private fun JsonObject.objectsAt(vararg keys: String): List<JsonObject> =
    keys.firstNotNullOfOrNull { key -> get(key) as? JsonArray }.asObjectListOrEmpty()

private fun JsonObject.toCreatorAuthor(): CreatorAuthor? {
    val id = stringOrNull("id", "author_id")?.trim()?.ifEmpty { null } ?: return null
    return CreatorAuthor(
        id = id,
        name = stringOrNull("author_name", "name"),
        avatar = stringOrNull("author_avatar", "avatar"),
        background = stringOrNull("background_image"),
        updated = stringOrNull("update_date", "updated_at")
    )
}

private fun JsonObject.toCreatorWork(): CreatorWork? {
    val id = stringOrNull("id", "work_id")?.trim()?.ifEmpty { null } ?: return null
    return CreatorWork(
        id = id,
        title = stringOrNull("work_title", "title", "name"),
        image = stringOrNull("work_image", "image", "cover"),
        author = stringOrNull("author_name", "author"),
        raw = toRawMap()
    )
}

private fun JsonObject.toNovelSummary(): NovelSummary? {
    val id = stringOrNull("id", "nid")?.trim()?.ifEmpty { null } ?: return null
    return NovelSummary(
        id = id,
        name = stringOrNull("name", "title"),
        author = stringOrNull("author") ?: stringListOrEmpty("author").firstOrNull(),
        image = stringOrNull("image", "cover"),
        lastChapter = stringOrNull("last_chapter_title")
    )
}

private fun JsonObject.toNovelPage(): NovelPage =
    NovelPage(intOrNull("total", "count"), objectsAt("list", "content").mapNotNull { it.toNovelSummary() })

private fun JsonObject.toBlogSummary(): BlogSummary? {
    val id = stringOrNull("id", "bid")?.trim()?.ifEmpty { null } ?: return null
    return BlogSummary(
        id = id,
        title = stringOrNull("title", "name"),
        image = stringOrNull("image", "photo", "cover", "img"),
        date = stringOrNull("date", "created_at", "addtime"),
        author = stringOrNull("author", "username")
    )
}

/** True when the first present field of [names] is `true` or a non-zero number. */
private fun JsonObject.flag(vararg names: String): Boolean {
    val value = names.firstNotNullOfOrNull { name -> (get(name) as? JsonPrimitive)?.takeUnless { it == JsonNull } } ?: return false
    val text = value.content.trim()
    return text.equals("true", ignoreCase = true) || (text.toIntOrNull() ?: 0) != 0
}
