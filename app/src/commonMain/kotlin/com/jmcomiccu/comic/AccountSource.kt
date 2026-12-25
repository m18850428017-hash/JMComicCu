package com.jmcomiccu.comic

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlinx.datetime.LocalDate

/** Signed-in account summary. */
@Immutable
@Serializable
data class UserAccount(
    val id: String,
    val username: String,
    val avatarUrl: String? = null,
    val level: Int? = null,
    val levelName: String? = null,
    val exp: Int? = null,
    val nextLevelExp: Int? = null,
    val coins: Int? = null,
    val favoriteCount: Int? = null,
    val favoriteLimit: Int? = null,
)

/** Running daily check-in event. */
@Immutable
data class DailyCheckIn(
    val dailyId: String,
    val eventName: String,
    val progress: String?,
    val days: List<DailyDay>,
    val signedToday: Boolean,
)

/** One day of a check-in event. */
@Immutable
data class DailyDay(
    val label: String,
    val signed: Boolean,
    val bonus: Boolean,
) {
    /** Day of month of [label]; null when the label has no trailing number. */
    val dayOfMonth: Int? get() = label.takeLastWhile(Char::isDigit).toIntOrNull()
}

/** Sort order of the favorites list. */
enum class FavoriteOrder(val code: String) {
    Added("mr"),
    Updated("mp"),
}

/** Favorite folder of the account. */
@Immutable
data class FavoriteFolder(val id: String, val name: String)

/** One page of favorites with the folders of the account. */
@Immutable
data class FavoritesPage(val page: ComicPage, val folders: List<FavoriteFolder>)

/** Album comment with its replies. */
@Immutable
data class AlbumComment(
    val id: String,
    val username: String,
    val content: String,
    val createdAt: String,
    val likes: Int?,
    val replies: List<AlbumComment>,
    val avatarUrl: String? = null,
)

/** One page of album comments. */
@Immutable
data class CommentPage(val comments: List<AlbumComment>, val total: Int?)

/** Notification groups of the site. */
enum class NotificationKind(val code: String) {
    All("all"),
    Follow("comic_follow"),
    Site("site_notice"),
}

/** Site notification. */
@Immutable
data class SiteNotification(
    val id: String,
    val title: String,
    val content: String,
    val date: String,
    val read: Boolean,
    val albumId: String?,
)

/** One page of site notifications. */
@Immutable
data class NotificationPage(val items: List<SiteNotification>, val total: Int?)

/** Account features of the comic service; every call except [login] and [comments] needs a signed-in session. */
interface AccountSource {
    /** Signs in and stores the session cookies. */
    suspend fun login(username: String, password: String): Outcome<UserAccount>

    /** Drops the session cookies. */
    fun logout()

    /** One page of the favorites in [folderId]; an empty id lists every favorite. */
    suspend fun favorites(page: Int, order: FavoriteOrder, folderId: String = ""): Outcome<FavoritesPage>

    /** Adds or removes a favorite; returns the new state. */
    suspend fun toggleFavorite(albumId: String, current: Boolean): Outcome<Boolean>

    /** Creates a favorite folder. */
    suspend fun addFolder(name: String): Outcome<Unit>

    /** Renames a favorite folder. */
    suspend fun renameFolder(folderId: String, name: String): Outcome<Unit>

    /** Deletes a favorite folder. */
    suspend fun deleteFolder(folderId: String): Outcome<Unit>

    /** Moves favorites into a folder. */
    suspend fun moveToFolder(albumIds: List<String>, folderId: String): Outcome<Unit>

    /** Likes an album. */
    suspend fun like(albumId: String): Outcome<Unit>

    /** One page of the watch history kept by the server. */
    suspend fun watchHistory(page: Int): Outcome<ComicPage>

    /** Removes one album from the server watch history. */
    suspend fun deleteWatchHistory(albumId: String): Outcome<Unit>

    /** Current check-in event; null when none is running. */
    suspend fun dailyCheckIn(userId: String): Outcome<DailyCheckIn?>

    /** Checks in for today; returns the message of the server. */
    suspend fun checkIn(userId: String, dailyId: String): Outcome<String>

    /** Checks in for a past [date] of the event; returns the message of the server. */
    suspend fun makeUpCheckIn(userId: String, dailyId: String, date: LocalDate): Outcome<String>

    /** One page of the comments of an album. */
    suspend fun comments(albumId: String, page: Int): Outcome<CommentPage>

    /** Posts a comment, or a reply to [replyTo]; returns the message of the server. */
    suspend fun postComment(albumId: String, text: String, replyTo: String? = null): Outcome<String>

    /** Favorite tags of the account. */
    suspend fun tagFavorites(): Outcome<List<String>>

    /** Adds or removes favorite tags. */
    suspend fun updateTagFavorites(tags: List<String>, add: Boolean): Outcome<Unit>

    /** One page of site notifications. */
    suspend fun notifications(kind: NotificationKind, page: Int): Outcome<NotificationPage>

    /** Marks a notification as read. */
    suspend fun markNotificationRead(id: String): Outcome<Unit>
}

/** Comic data and account features of one backend. */
interface ComicService : ComicSource, AccountSource, LineSource, ExploreSource, MemberSource
