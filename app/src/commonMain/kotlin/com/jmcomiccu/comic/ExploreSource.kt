package com.jmcomiccu.comic

import androidx.compose.runtime.Immutable

/** One page of [items]; [total] is null when the server does not tell. */
@Immutable
data class Paged<T>(val items: List<T>, val total: Int?)

/** Issues and kinds of the weekly picks. */
@Immutable
data class WeekMenu(val issues: List<WeekOption>, val kinds: List<WeekOption>)

/** One choice of the weekly picks. */
@Immutable
data class WeekOption(val id: String, val title: String)

/** One creator. */
@Immutable
data class Creator(
    val id: String,
    val name: String,
    val avatarUrl: String?,
    val coverUrl: String?,
    val updated: String,
)

/** One creator work in a list. */
@Immutable
data class CreatorWorkCard(
    val id: String,
    val title: String,
    val imageUrl: String?,
    val author: String,
)

/** Creator work with its text, images and related works. */
@Immutable
data class CreatorWorkView(
    val id: String,
    val title: String,
    val text: String,
    val images: List<String>,
    val related: List<CreatorWorkCard>,
)

/** One novel in a list. */
@Immutable
data class NovelCard(
    val id: String,
    val title: String,
    val author: String,
    val coverUrl: String?,
    val lastChapter: String,
)

/** One chapter of a novel. */
@Immutable
data class NovelChapterItem(val id: String, val title: String, val isNew: Boolean)

/** Novel details. */
@Immutable
data class NovelInfo(
    val id: String,
    val title: String,
    val author: String,
    val coverUrl: String?,
    val description: String,
    val tags: List<String>,
    val views: Int?,
    val likes: Int?,
    val updated: String,
    val status: String,
    val chapters: List<NovelChapterItem>,
    val related: List<NovelCard>,
)

/** Text of a novel chapter split into paragraphs. */
@Immutable
data class NovelText(val title: String, val paragraphs: List<String>)

/** One article in a list. */
@Immutable
data class ArticleCard(
    val id: String,
    val title: String,
    val imageUrl: String?,
    val date: String,
    val author: String,
)

/** Article details. */
@Immutable
data class ArticleInfo(
    val id: String,
    val title: String,
    val paragraphs: List<String>,
    val images: List<String>,
    val tags: List<String>,
    val likes: Int?,
    val liked: Boolean,
    val relatedComics: List<ComicCard>,
    val relatedArticles: List<ArticleCard>,
)

/** Catalog features beyond albums: new and random albums, schedules, creators, novels and articles. */
interface ExploreSource {
    /** Hot search tags. */
    suspend fun hotTags(): Outcome<List<String>>

    /** Newest albums. */
    suspend fun latest(page: Int): Outcome<ComicPage>

    /** Random recommended albums; each call returns a new set. */
    suspend fun randomRecommend(): Outcome<ComicPage>

    /** Issues and kinds of the weekly picks. */
    suspend fun weekMenu(): Outcome<WeekMenu>

    /** Albums of one weekly issue and kind. */
    suspend fun weekComics(issueId: String, kindId: String, page: Int): Outcome<ComicPage>

    /** Serials updated on [day]: 1 to 7 for Monday to Sunday, 0 for finished series. */
    suspend fun serials(day: Int, page: Int): Outcome<ComicPage>

    /** Creators matching [query]. */
    suspend fun creators(page: Int, query: String): Outcome<Paged<Creator>>

    /** Creator works matching [query]. */
    suspend fun creatorWorks(page: Int, query: String): Outcome<Paged<CreatorWorkCard>>

    /** Works of one creator. */
    suspend fun authorWorks(authorId: String): Outcome<List<CreatorWorkCard>>

    /** One creator work. */
    suspend fun creatorWork(workId: String): Outcome<CreatorWorkView>

    /** Novels; [order] is empty for the default order. */
    suspend fun novels(page: Int, order: String): Outcome<Paged<NovelCard>>

    /** Novels matching [query]. */
    suspend fun searchNovels(query: String, page: Int): Outcome<Paged<NovelCard>>

    /** Novel details. */
    suspend fun novel(novelId: String): Outcome<NovelInfo>

    /** Text of a novel chapter. */
    suspend fun novelChapter(chapterId: String): Outcome<NovelText>

    /** Articles of [type]; an empty type lists all. */
    suspend fun articles(page: Int, type: String): Outcome<Paged<ArticleCard>>

    /** Article details. */
    suspend fun article(articleId: String): Outcome<ArticleInfo>
}

/** Album followed for serial updates. */
@Immutable
data class TrackedComic(val card: ComicCard, val updatedAtSeconds: Long?)

/** One tag of the tag block setting. */
@Immutable
data class BlockTagItem(val tag: String, val blocked: Boolean)

/** Tag block setting of the account. */
@Immutable
data class TagBlockState(
    val tags: List<BlockTagItem>,
    val editable: Boolean,
    val unlocked: Boolean,
    val level: Int?,
    val lockReason: String?,
    val nextEditableAt: String?,
)

/** Task groups of the account. */
enum class TaskKind(val code: String) {
    Title("title"),
    Badge("badge"),
    Coin("coin"),
    Exp("exp"),
}

/** One task, title or badge. */
@Immutable
data class AccountTask(val id: String, val name: String, val content: String, val done: Boolean)

/** Tasks of one group with the server message. */
@Immutable
data class TaskList(val tasks: List<AccountTask>, val message: String)

/** One month of the check-in history; [imageUrl] is null for a month without a record. */
@Immutable
data class CheckInEvent(val id: String, val month: String, val imageUrl: String?)

/** Packaged download of an album. */
@Immutable
data class OfficialArchive(val url: String, val size: String, val title: String)

/** Account tools beyond favorites and history; most calls need a signed-in session. */
interface MemberSource {
    /** Albums followed for serial updates. */
    suspend fun trackedComics(page: Int): Outcome<Paged<TrackedComic>>

    /** Follows or unfollows the serial updates of an album; returns the server message. */
    suspend fun toggleTracking(albumId: String): Outcome<String>

    /** Number of unread notifications. */
    suspend fun unreadCount(): Outcome<Int>

    /** Deletes an own comment; returns the server message. */
    suspend fun deleteComment(commentId: String, albumId: String): Outcome<String>

    /** Tag block setting. */
    suspend fun tagBlock(): Outcome<TagBlockState>

    /** Saves the blocked tags; returns the server message. */
    suspend fun saveTagBlock(tags: List<String>): Outcome<String>

    /** Creates an account; returns the server message. */
    suspend fun register(username: String, email: String, password: String, gender: String): Outcome<String>

    /** Confirms a new account with the mailed code; returns the server message. */
    suspend fun confirmRegister(username: String, code: String): Outcome<String>

    /** Sends a password reset mail; returns the server message. */
    suspend fun forgotPassword(email: String): Outcome<String>

    /** Tasks of one group. */
    suspend fun tasks(kind: TaskKind): Outcome<TaskList>

    /** Wears a title or badge; returns the server message. */
    suspend fun applyTask(kind: TaskKind, userId: String, taskId: String): Outcome<String>

    /** Years that have a check-in history. */
    suspend fun checkInYears(userId: String): Outcome<List<String>>

    /** Months of the check-in history in [year]. */
    suspend fun checkInEvents(year: String): Outcome<List<CheckInEvent>>

    /** Packaged download of an album. */
    suspend fun officialArchive(albumId: String): Outcome<OfficialArchive>

    /** Favorite novels. */
    suspend fun novelFavorites(page: Int): Outcome<Paged<NovelCard>>

    /** Adds or removes a favorite novel; returns the server message. */
    suspend fun toggleNovelFavorite(novelId: String): Outcome<String>

    /** Likes an article; returns the server message. */
    suspend fun likeArticle(articleId: String): Outcome<String>
}

/** Absolute address of a media [path] on [host]; null for an empty path. */
internal fun mediaUrl(host: String, path: String?): String? {
    val value = path?.trim().orEmpty()
    if (value.isEmpty()) return null
    if (value.startsWith("http://") || value.startsWith("https://") || value.startsWith("data:") || value.startsWith("demo://")) return value
    if (value.startsWith("//")) return "https:$value"
    val base = host.trim().trimEnd('/').let { if (it.startsWith("http")) it else "https://$it" }
    return "$base/${value.trimStart('/')}"
}

/** Paragraphs of an HTML fragment as plain text. */
internal fun htmlParagraphs(html: String): List<String> =
    html.replace(Regex("""(?i)<br\s*/?>|</p>|</div>|</h\d>"""), "\n")
        .replace(Regex("""<[^>]+>"""), "")
        .let(::decodeEntities)
        .lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }

/** Image addresses of an HTML fragment. */
internal fun htmlImages(html: String): List<String> =
    Regex("""(?i)<img[^>]+src\s*=\s*["']([^"']+)["']""").findAll(html).map { it.groupValues[1] }.distinct().toList()

private fun decodeEntities(text: String): String = text
    .replace("&nbsp;", " ")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&amp;", "&")
