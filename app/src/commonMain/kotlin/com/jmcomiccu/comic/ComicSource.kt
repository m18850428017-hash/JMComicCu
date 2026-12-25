package com.jmcomiccu.comic

/** Comic data used by the pages. */
interface ComicSource {
    /** Promoted groups of the home page. */
    suspend fun homeSections(): Outcome<List<HomeSection>>

    /** Next page of a home group. */
    suspend fun sectionPage(section: HomeSection, page: Int): Outcome<ComicPage>

    /** Ranking or category listing. */
    suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage>

    /** Keyword, tag or JM id search. */
    suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage>

    /** Album details with chapters and related albums. */
    suspend fun detail(albumId: String): Outcome<ComicDetail>

    /** Image pages of a chapter. */
    suspend fun chapter(chapterId: String): Outcome<ReaderChapter>
}

private val EventSectionTitle = Regex("""^\s*C\d{2,3}(?!\d)""", RegexOption.IGNORE_CASE)

/** True for convention event groups such as "C108推荐本本". */
internal fun isEventSection(title: String): Boolean = EventSectionTitle.containsMatchIn(title)
