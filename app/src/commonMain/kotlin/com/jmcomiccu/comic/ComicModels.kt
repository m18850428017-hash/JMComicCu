package com.jmcomiccu.comic

import androidx.compose.runtime.Immutable
import io.kazusa.jmcomic.core.api.HomePromoteSection
import io.kazusa.jmcomic.core.image.ImagePlan

/** Result of a comic request: a value or a message for the user. */
sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Err(val message: String) : Outcome<Nothing>
}

/** One comic in a list or grid. */
@Immutable
data class ComicCard(
    val id: String,
    val title: String,
    val author: String,
    val coverUrl: String,
)

/** One page of a paged comic list. */
@Immutable
data class ComicPage(
    val comics: List<ComicCard>,
    val total: Int?,
)

/** A promoted group on the home page. */
@Immutable
data class HomeSection(
    val id: String,
    val title: String,
    val comics: List<ComicCard>,
    val source: HomePromoteSection,
)

/** One chapter of an album; [name] is null when the chapter has no title of its own. */
@Immutable
data class ComicChapter(
    val id: String,
    val number: Int,
    val name: String?,
)

/** Full album information for the detail page. */
@Immutable
data class ComicDetail(
    val id: String,
    val title: String,
    val authors: List<String>,
    val description: String,
    val coverUrl: String,
    val pageCount: Int?,
    val views: Int?,
    val likes: Int?,
    val commentCount: Int?,
    val tags: List<String>,
    val works: List<String>,
    val actors: List<String>,
    val chapters: List<ComicChapter>,
    val related: List<ComicCard>,
    val favorite: Boolean,
    val liked: Boolean,
)

/** One image of a chapter, with the plan that restores its scrambled segments. */
@Immutable
data class ReaderPage(
    val index: Int,
    val url: String,
    val plan: ImagePlan,
    val headers: Map<String, String>,
)

/** Pages of a loaded chapter. */
@Immutable
data class ReaderChapter(
    val chapterId: String,
    val pages: List<ReaderPage>,
)
