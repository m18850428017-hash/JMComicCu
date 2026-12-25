package com.jmcomiccu.navigation

import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavKey

/** Destinations of the app navigation stack. */
@Serializable
sealed interface AppRoute : NavKey {
    @Serializable
    data object Main : AppRoute

    @Serializable
    data object AppSettings : AppRoute

    @Serializable
    data object Theme : AppRoute

    @Serializable
    data object NavTabs : AppRoute

    @Serializable
    data object HomeBackground : AppRoute

    @Serializable
    data object GlassIntensity : AppRoute

    @Serializable
    data object About : AppRoute

    @Serializable
    data object Backup : AppRoute

    @Serializable
    data object Licenses : AppRoute

    @Serializable
    data object Contributors : AppRoute

    @Serializable
    data object Agreement : AppRoute

    @Serializable
    data object Register : AppRoute

    @Serializable
    data object Favorites : AppRoute

    @Serializable
    data object History : AppRoute

    @Serializable
    data object Lines : AppRoute

    @Serializable
    data object Downloads : AppRoute

    @Serializable
    data object Bookshelf : AppRoute

    @Serializable
    data object ShelfGroups : AppRoute

    @Serializable
    data object TagFavorites : AppRoute

    @Serializable
    data object Notifications : AppRoute

    @Serializable
    data object DownloadSettings : AppRoute

    @Serializable
    data class Ranking(val category: String = "") : AppRoute

    @Serializable
    data object Latest : AppRoute

    @Serializable
    data object RandomPicks : AppRoute

    @Serializable
    data object WeekPicks : AppRoute

    @Serializable
    data object Serials : AppRoute

    @Serializable
    data object Featured : AppRoute

    @Serializable
    data object Creators : AppRoute

    @Serializable
    data class CreatorAuthor(val authorId: String, val name: String = "") : AppRoute

    @Serializable
    data class CreatorWork(val workId: String, val title: String = "") : AppRoute

    @Serializable
    data object Novels : AppRoute

    @Serializable
    data class Novel(val novelId: String) : AppRoute

    @Serializable
    data class NovelReader(val novelId: String, val chapterId: String) : AppRoute

    @Serializable
    data object Articles : AppRoute

    @Serializable
    data class Article(val articleId: String) : AppRoute

    @Serializable
    data object Tracking : AppRoute

    @Serializable
    data object TagBlock : AppRoute

    @Serializable
    data object Tasks : AppRoute

    @Serializable
    data object CheckInHistory : AppRoute

    @Serializable
    data object Interests : AppRoute

    @Serializable
    data object ReadingStats : AppRoute

    @Serializable
    data class Comments(val albumId: String, val title: String = "", val compose: Boolean = false) : AppRoute

    @Serializable
    data class DownloadAlbum(val albumId: String) : AppRoute

    @Serializable
    data class Search(val query: String = "") : AppRoute

    @Serializable
    data class AlbumDetail(val albumId: String) : AppRoute

    @Serializable
    data class Reader(val albumId: String, val chapterId: String) : AppRoute

    @Serializable
    data object Together : AppRoute
}
