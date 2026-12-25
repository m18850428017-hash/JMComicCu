package com.jmcomiccu.comic

import kotlin.concurrent.Volatile

import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime

import com.jmcomiccu.data.TextStore
import com.jmcomiccu.data.searchExcluding
import com.jmcomiccu.data.withoutBlocked
import io.kazusa.jmcomic.core.api.AlbumDetail
import io.kazusa.jmcomic.core.api.AlbumSummary
import io.kazusa.jmcomic.core.api.CategoryFilter
import io.kazusa.jmcomic.core.api.DailyCheckInfo
import io.kazusa.jmcomic.core.api.HomePromoteSection
import io.kazusa.jmcomic.core.api.RelatedAlbum
import io.kazusa.jmcomic.core.api.RemoteSetting
import io.kazusa.jmcomic.core.api.UserProfile
import io.kazusa.jmcomic.core.chapter.ChapterTemplate
import io.kazusa.jmcomic.core.download.ImageHttpHeaders
import io.kazusa.jmcomic.core.image.ImagePipeline
import io.kazusa.jmcomic.core.image.ImageUrl
import io.kazusa.jmcomic.core.network.ApiEndpointSelection
import io.kazusa.jmcomic.core.protocol.JmxProtocolConstants
import io.kazusa.jmcomic.core.result.JmxError
import io.kazusa.jmcomic.core.result.JmxResult
import io.kazusa.jmcomic.core.result.map
import io.kazusa.jmcomic.core.result.toUserMessage
import io.kazusa.jmcomic.core.runtime.InitStepResult
import io.kazusa.jmcomic.core.runtime.JmxCore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.datetime.LocalDate
import com.jmcomiccu.platform.todayLocalDate

/**
 * Comic data for the pages, mapped from [JmxCore] results.
 *
 * @param shuntStore id of the image source picked by hand; empty when the image server is chosen automatically.
 */
class ComicRepository(
    private val core: JmxCore,
    private val shuntStore: TextStore,
    private val blockedWords: () -> List<String> = { emptyList() },
) : ComicService {
    private val pipeline = ImagePipeline()
    private val chapterCache = LinkedHashMap<String, ReaderChapter>()
    private val chapterLock = Mutex()

    @Volatile
    private var remoteSetting: RemoteSetting? = null

    private val imageHost: String get() = core.imageHostRegistry.current()

    /** Resolves the API domains and remote settings once per process. */
    private suspend fun ensureReady() {
        val init = core.initializer.initialize()
        val setting = (init.settingFetch as? InitStepResult.Success)?.value
        if (setting != null) remoteSetting = setting
        core.imageHostRegistry.rememberRemoteHost(setting?.imageHost)
    }

    override suspend fun lines(): Outcome<LineState> = withContext(Dispatchers.IO) {
        try {
            ensureReady()
            val setting = remoteSetting
                ?: (core.settingApi.fetchSetting() as? JmxResult.Success)?.value?.also { remoteSetting = it }
            val now = platformCurrentTimeMillis()
            val endpoints = core.endpointManager
            Outcome.Ok(
                LineState(
                    apiManual = (endpoints.selection() as? ApiEndpointSelection.Manual)?.url?.host,
                    apiCurrent = (endpoints.current() as? JmxResult.Success)?.value?.host,
                    apiHosts = endpoints.all().map { endpoint ->
                        LineHost(
                            host = endpoint.url.host,
                            latencyMillis = endpoint.averageLatencyMillis ?: endpoint.lastLatencyMillis,
                            available = endpoint.isAvailableAt(now),
                        )
                    },
                    shunt = shuntStore.read()?.ifBlank { null },
                    shunts = setting?.shunts.orEmpty().map { ImageShunt(it.id, it.name) },
                    imageCurrent = core.imageHostRegistry.currentHost(),
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Outcome.Err(error.message.orEmpty())
        }
    }

    override suspend fun probeApiHosts(): List<LineProbe> = withContext(Dispatchers.IO) {
        core.endpointProber.probeAll().map { result ->
            LineProbe(
                host = result.url.toHttpUrlOrNull()?.host ?: result.url,
                latencyMillis = result.latencyMillis.takeIf { result.success },
            )
        }
    }

    override fun useApiHost(host: String?): Outcome<Unit> {
        if (host == null) {
            core.endpointController.useAutoSelection()
            return Outcome.Ok(Unit)
        }
        return when (val result = core.endpointController.useManualEndpoint("https://$host")) {
            is JmxResult.Success -> Outcome.Ok(Unit)
            is JmxResult.Failure -> Outcome.Err(result.error.toUserMessage().userMessage)
        }
    }

    override suspend fun useShunt(id: String?): Outcome<Unit> {
        if (id == null) {
            core.imageHostRegistry.useManualHost(null)
            shuntStore.write(null)
            chapterLock.withLock { chapterCache.clear() }
            return Outcome.Ok(Unit)
        }
        return when (val outcome = call { core.settingApi.fetchSetting(shunt = id) }) {
            is Outcome.Err -> outcome
            is Outcome.Ok -> {
                val host = outcome.value.imageHost?.ifBlank { null } ?: return Outcome.Err("")
                core.imageHostRegistry.useManualHost(host)
                shuntStore.write(id)
                chapterLock.withLock { chapterCache.clear() }
                Outcome.Ok(Unit)
            }
        }
    }

    /** Promoted groups of the home page. */
    override suspend fun homeSections(): Outcome<List<HomeSection>> = call {
        ensureReady()
        val host = imageHost
        core.libraryApi.promotedSections().map { sections ->
            sections
                .filter { it.type?.trim()?.lowercase() in PagedSectionTypes }
                .mapIndexedNotNull { index, section -> section.toHomeSection(index, host)?.unblocked() }
                .distinctBy { it.id }
        }
    }

    /** Next page of a home group. */
    override suspend fun sectionPage(section: HomeSection, page: Int): Outcome<ComicPage> = call {
        val host = imageHost
        core.libraryApi.promotedSectionPage(section.source, page).map { result ->
            ComicPage(result.content.toCards(host), result.total).unblocked()
        }
    }

    /** Ranking or category listing. */
    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> = call {
        ensureReady()
        val host = imageHost
        core.libraryApi.categoriesFilter(
            CategoryFilter(page = page, time = time, category = category, order = order),
        ).map { result -> ComicPage(result.content.toCards(host), result.total).unblocked() }
    }

    /** Keyword, tag or JM id search. */
    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = call {
        ensureReady()
        val host = imageHost
        val text = searchExcluding(query, blockedWords())
        core.albumApi.searchResolved(query = text, page = page, order = order).map { result ->
            ComicPage(result.content.toCards(host), result.total).unblocked()
        }
    }

    /** Album detail with chapters and related albums. */
    override suspend fun detail(albumId: String): Outcome<ComicDetail> = call {
        ensureReady()
        val host = imageHost
        core.albumApi.detailFull(albumId).map { it.toDetail(host) }
    }

    override suspend fun login(username: String, password: String): Outcome<UserAccount> = call(retryOnAuth = false) {
        ensureReady()
        val host = imageHost
        core.userApi.login(username, password).map { session ->
            session.profile.toAccount(host, fallbackName = username)
        }
    }

    override fun logout() = core.userApi.logout()

    override suspend fun favorites(page: Int, order: FavoriteOrder, folderId: String): Outcome<FavoritesPage> = call {
        ensureReady()
        val host = imageHost
        core.libraryApi.favoritePage(page = page, order = order.code, folderId = folderId.toIntOrNull() ?: 0).map { result ->
            FavoritesPage(
                page = ComicPage(result.content.toCards(host), result.total),
                folders = result.folders.mapNotNull { folder ->
                    val name = folder.name?.decodeHtml()?.trim()?.ifBlank { null } ?: return@mapNotNull null
                    folder.id.trim().ifBlank { null }?.let { FavoriteFolder(it, name) }
                }.distinctBy { it.id },
            )
        }
    }

    override suspend fun addFolder(name: String): Outcome<Unit> = call {
        core.communityApi.addFavoriteFolder(name).map { }
    }

    override suspend fun renameFolder(folderId: String, name: String): Outcome<Unit> = call {
        core.communityApi.renameFavoriteFolder(folderId, name).map { }
    }

    override suspend fun deleteFolder(folderId: String): Outcome<Unit> = call {
        core.communityApi.deleteFavoriteFolder(folderId).map { }
    }

    override suspend fun moveToFolder(albumIds: List<String>, folderId: String): Outcome<Unit> = call {
        core.interactionApi.moveFavoritesToFolder(albumIds, folderId.toIntOrNull() ?: 0).map { }
    }

    override suspend fun makeUpCheckIn(userId: String, dailyId: String, date: LocalDate): Outcome<String> = call {
        core.communityApi.makeUpCheckIn(userId, dailyId, date.toString()).map { it.message?.decodeHtml()?.trim().orEmpty() }
    }

    override suspend fun comments(albumId: String, page: Int): Outcome<CommentPage> = call {
        ensureReady()
        val host = imageHost
        core.interactionApi.albumComments(albumId, page).map { result ->
            CommentPage(
                comments = result.comments.mapIndexed { index, item -> item.toComment("$page-$index", host) },
                total = result.total,
            )
        }
    }

    override suspend fun postComment(albumId: String, text: String, replyTo: String?): Outcome<String> = call {
        when (val result = core.interactionApi.commentAlbum(albumId, text.trim(), status = CommentStatus, commentId = replyTo)) {
            is JmxResult.Failure -> result
            is JmxResult.Success -> {
                val message = result.value.message?.decodeHtml()?.trim().orEmpty()
                if (result.value.status?.trim()?.lowercase() != "ok") {
                    JmxResult.Failure(JmxError.Schema(message, field = "status"))
                } else {
                    JmxResult.Success(message)
                }
            }
        }
    }

    override suspend fun tagFavorites(): Outcome<List<String>> = call {
        core.communityApi.tagFavorites().map { tags -> tags.map { it.decodeHtml().trim() }.filter { it.isNotEmpty() } }
    }

    override suspend fun updateTagFavorites(tags: List<String>, add: Boolean): Outcome<Unit> = call {
        core.communityApi.updateTagFavorites(tags, add).map { }
    }

    override suspend fun notifications(kind: NotificationKind, page: Int): Outcome<NotificationPage> = call {
        ensureReady()
        core.communityApi.notifications(kind.code, page).map { result ->
            NotificationPage(
                items = result.items.map { item ->
                    SiteNotification(
                        id = item.id,
                        title = item.title?.decodeHtml()?.trim().orEmpty(),
                        content = item.content?.decodeHtml()?.trim().orEmpty(),
                        date = item.date?.trim().orEmpty(),
                        read = item.read,
                        albumId = item.albumId,
                    )
                },
                total = result.total,
            )
        }
    }

    override suspend fun markNotificationRead(id: String): Outcome<Unit> = call {
        core.communityApi.markNotification(id, read = true).map { }
    }

    override suspend fun toggleFavorite(albumId: String, current: Boolean): Outcome<Boolean> = call {
        core.interactionApi.favoriteAlbum(albumId).map { result ->
            when (result.type?.trim()?.lowercase()) {
                "add" -> true
                "remove" -> false
                else -> !current
            }
        }
    }

    override suspend fun like(albumId: String): Outcome<Unit> = call {
        core.interactionApi.likeAlbum(albumId).map { }
    }

    override suspend fun watchHistory(page: Int): Outcome<ComicPage> = call {
        ensureReady()
        val host = imageHost
        core.libraryApi.watchList(page).map { result -> ComicPage(result.content.toCards(host), result.total) }
    }

    override suspend fun deleteWatchHistory(albumId: String): Outcome<Unit> = call {
        core.libraryApi.deleteWatchHistory(albumId)
    }

    override suspend fun dailyCheckIn(userId: String): Outcome<DailyCheckIn?> = call {
        ensureReady()
        core.libraryApi.dailyInfo(userId).map { info -> info?.toCheckIn(todayLocalDate().dayOfMonth) }
    }

    override suspend fun checkIn(userId: String, dailyId: String): Outcome<String> = call {
        core.libraryApi.dailyCheck(userId, dailyId).map { it.message?.decodeHtml()?.trim().orEmpty() }
    }

    /** Image pages of a chapter; the last few chapters stay cached. */
    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> = chapterLock.withLock {
        chapterCache.remove(chapterId)?.let { cached ->
            chapterCache[chapterId] = cached
            return Outcome.Ok(cached)
        }
        val outcome = withContext(Dispatchers.IO) {
            try {
                ensureReady()
                loadChapter(chapterId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Outcome.Err(error.message.orEmpty())
            }
        }
        if (outcome is Outcome.Ok) {
            chapterCache[chapterId] = outcome.value
            while (chapterCache.size > ChapterCacheSize) chapterCache.remove(chapterCache.keys.first())
        }
        outcome
    }

    private suspend fun loadChapter(chapterId: String): Outcome<ReaderChapter> {
        val fromDetail = (core.chapterApi.detail(chapterId) as? JmxResult.Success)?.value
        if (fromDetail != null && fromDetail.pageArr.isNotEmpty()) {
            val numericId = fromDetail.id.toIntOrNull() ?: chapterId.toIntOrNull()
            if (numericId != null) {
                val scrambleId = fromDetail.scrambleId
                    ?: core.chapterApi.cachedScrambleId(fromDetail.id, fromDetail.albumId)
                    ?: JmxProtocolConstants.Scramble220980
                return ChapterTemplate(
                    albumId = numericId,
                    scrambleId = scrambleId,
                    speed = "",
                    imageHost = fromDetail.imageDomain ?: imageHost,
                    chapterId = fromDetail.id,
                    cacheSuffix = "",
                    imageFileNames = fromDetail.pageArr,
                ).toReaderChapter()
            }
        }
        val template = withTimeoutOrNull(ChapterTimeoutMillis) {
            core.chapterApi.template(chapterId, shunt = shuntStore.read()?.ifBlank { null } ?: DefaultShunt)
        } ?: return Outcome.Err("")
        return when (template) {
            is JmxResult.Success -> template.value.toReaderChapter()
            is JmxResult.Failure -> Outcome.Err(template.error.toUserMessage().userMessage)
        }
    }

    private fun ChapterTemplate.toReaderChapter(): Outcome<ReaderChapter> {
        core.imageHostRegistry.rememberHost(imageHost)
        val headers = ImageHttpHeaders.default(refererHost = imageHost)
        val pages = imageUrls.mapIndexed { index, url ->
            ReaderPage(
                index = index,
                url = url,
                plan = pipeline.plan(url, albumId, scrambleId),
                headers = headers,
            )
        }
        return if (pages.isEmpty()) Outcome.Err("") else Outcome.Ok(ReaderChapter(chapterId, pages))
    }

    override suspend fun hotTags(): Outcome<List<String>> = call {
        ensureReady()
        core.exploreApi.hotTags()
    }

    override suspend fun latest(page: Int): Outcome<ComicPage> = albums { core.exploreApi.latest(page) }

    override suspend fun randomRecommend(): Outcome<ComicPage> = albums { core.exploreApi.randomRecommend() }

    override suspend fun weekMenu(): Outcome<WeekMenu> = call {
        ensureReady()
        core.libraryApi.week().map { info ->
            WeekMenu(
                issues = info.categories.map { WeekOption(it.id, it.title?.decodeHtml()?.trim().orEmpty().ifEmpty { it.time.orEmpty() }) },
                kinds = info.types
                    .filterNot { it.id in HiddenWeekKinds }
                    .sortedBy { WeekKindOrder.indexOf(it.id).let { index -> if (index < 0) WeekKindOrder.size else index } }
                    .map { WeekOption(it.id, it.title?.decodeHtml()?.trim().orEmpty().ifEmpty { it.id }) },
            )
        }
    }

    override suspend fun weekComics(issueId: String, kindId: String, page: Int): Outcome<ComicPage> =
        albums { core.libraryApi.weekFilter(page = page, categoryId = issueId, typeId = kindId) }

    override suspend fun serials(day: Int, page: Int): Outcome<ComicPage> =
        albums { core.exploreApi.serialization(type = "all", date = day, page = page) }

    override suspend fun creators(page: Int, query: String): Outcome<Paged<Creator>> = call {
        ensureReady()
        val host = imageHost
        core.exploreApi.creators(page, query).map { result ->
            Paged(
                result.items.map {
                    Creator(
                        id = it.id,
                        name = it.name?.decodeHtml()?.trim().orEmpty(),
                        avatarUrl = mediaUrl(host, it.avatar),
                        coverUrl = mediaUrl(host, it.background),
                        updated = it.updated.orEmpty(),
                    )
                },
                result.total,
            )
        }
    }

    override suspend fun creatorWorks(page: Int, query: String): Outcome<Paged<CreatorWorkCard>> = call {
        ensureReady()
        val host = imageHost
        core.exploreApi.creatorWorks(page, query).map { result -> Paged(result.items.map { it.toWorkCard(host) }, result.total) }
    }

    override suspend fun authorWorks(authorId: String): Outcome<List<CreatorWorkCard>> = call {
        ensureReady()
        val host = imageHost
        core.exploreApi.authorWorks(authorId).map { works -> works.map { it.toWorkCard(host) } }
    }

    override suspend fun creatorWork(workId: String): Outcome<CreatorWorkView> = call {
        ensureReady()
        val host = imageHost
        val info = when (val result = core.exploreApi.creatorWorkInfo(workId)) {
            is JmxResult.Success -> result.value
            is JmxResult.Failure -> return@call result
        }
        core.exploreApi.creatorWorkContent(workId).map { content ->
            CreatorWorkView(
                id = info.id,
                title = info.title?.decodeHtml()?.trim().orEmpty(),
                text = htmlParagraphs(content.content.orEmpty()).joinToString("\n"),
                images = (content.images + htmlImages(content.content.orEmpty())).mapNotNull { mediaUrl(host, it) }.distinct(),
                related = info.related.map { it.toWorkCard(host) },
            )
        }
    }

    override suspend fun novels(page: Int, order: String): Outcome<Paged<NovelCard>> = call {
        ensureReady()
        val host = imageHost
        core.exploreApi.novels(page, order).map { result -> Paged(result.items.map { it.toNovelCard(host) }, result.total) }
    }

    override suspend fun searchNovels(query: String, page: Int): Outcome<Paged<NovelCard>> = call {
        ensureReady()
        val host = imageHost
        core.exploreApi.searchNovels(query, page).map { result -> Paged(result.items.map { it.toNovelCard(host) }, result.total) }
    }

    override suspend fun novel(novelId: String): Outcome<NovelInfo> = call {
        ensureReady()
        val host = imageHost
        core.exploreApi.novel(novelId).map { detail ->
            NovelInfo(
                id = detail.id,
                title = detail.name?.decodeHtml()?.trim().orEmpty(),
                author = detail.author?.trim().orEmpty(),
                coverUrl = mediaUrl(host, detail.image),
                description = htmlParagraphs(detail.description.orEmpty()).joinToString("\n"),
                tags = detail.tags.map { it.trim() }.filter { it.isNotEmpty() },
                views = detail.views,
                likes = detail.likes,
                updated = detail.updated.orEmpty(),
                status = detail.serialStatus.orEmpty(),
                chapters = detail.chapters.mapIndexed { index, chapter ->
                    NovelChapterItem(chapter.id, chapter.title?.decodeHtml()?.trim()?.ifEmpty { null } ?: "${index + 1}", chapter.isNew)
                },
                related = detail.related.map { it.toNovelCard(host) },
            )
        }
    }

    override suspend fun novelChapter(chapterId: String): Outcome<NovelText> = call {
        ensureReady()
        core.exploreApi.novelChapter(chapterId).map { text ->
            NovelText(text.name?.decodeHtml()?.trim().orEmpty(), htmlParagraphs(text.content))
        }
    }

    override suspend fun articles(page: Int, type: String): Outcome<Paged<ArticleCard>> = call {
        ensureReady()
        val host = imageHost
        core.exploreApi.blogs(page, type).map { result -> Paged(result.items.map { it.toArticleCard(host) }, result.total) }
    }

    override suspend fun article(articleId: String): Outcome<ArticleInfo> = call {
        ensureReady()
        val host = imageHost
        core.exploreApi.blog(articleId).map { blog ->
            ArticleInfo(
                id = blog.id,
                title = blog.title?.decodeHtml()?.trim().orEmpty(),
                paragraphs = htmlParagraphs(blog.content),
                images = htmlImages(blog.content).mapNotNull { mediaUrl(host, it) },
                tags = blog.tags,
                likes = blog.likes,
                liked = blog.liked,
                relatedComics = blog.relatedAlbums.toCards(host),
                relatedArticles = blog.relatedBlogs.map { it.toArticleCard(host) },
            )
        }
    }

    override suspend fun trackedComics(page: Int): Outcome<Paged<TrackedComic>> = call {
        val host = imageHost
        core.exploreApi.trackedAlbums(page).map { result ->
            Paged(
                result.items.map { item ->
                    TrackedComic(
                        card = ComicCard(
                            id = item.id,
                            title = item.name?.decodeHtml()?.trim()?.ifBlank { null } ?: "JM${item.id}",
                            author = "",
                            coverUrl = ImageUrl.resolveAlbumCover(imageHost = host, albumId = item.id, rawImage = item.image),
                        ),
                        updatedAtSeconds = item.updatedAt,
                    )
                },
                result.total,
            )
        }
    }

    override suspend fun toggleTracking(albumId: String): Outcome<String> = call {
        core.exploreApi.toggleTracking(albumId).map { it.decodeHtml().trim() }
    }

    override suspend fun unreadCount(): Outcome<Int> = call { core.exploreApi.unreadCounts().map { it.follow + it.site } }

    override suspend fun deleteComment(commentId: String, albumId: String): Outcome<String> =
        confirmed { core.exploreApi.deleteComment(commentId, albumId) }

    override suspend fun tagBlock(): Outcome<TagBlockState> = call {
        core.exploreApi.tagBlock().map { setting ->
            TagBlockState(
                tags = setting.tags.map { BlockTagItem(it.tag, it.blocked) },
                editable = setting.editable,
                unlocked = setting.unlocked,
                level = setting.level,
                lockReason = setting.lockReason?.decodeHtml()?.trim(),
                nextEditableAt = setting.nextEditableAt,
            )
        }
    }

    override suspend fun saveTagBlock(tags: List<String>): Outcome<String> = call {
        core.exploreApi.saveTagBlock(tags).map { it.decodeHtml().trim() }
    }

    override suspend fun register(username: String, email: String, password: String, gender: String): Outcome<String> =
        confirmed { core.exploreApi.register(username, email, password, gender) }

    override suspend fun confirmRegister(username: String, code: String): Outcome<String> =
        confirmed { core.exploreApi.confirmRegister(username, code) }

    override suspend fun forgotPassword(email: String): Outcome<String> = confirmed { core.exploreApi.forgotPassword(email) }

    override suspend fun tasks(kind: TaskKind): Outcome<TaskList> = call {
        core.exploreApi.tasks(kind.code).map { page ->
            TaskList(
                tasks = page.items.map {
                    AccountTask(it.id, it.name?.decodeHtml()?.trim().orEmpty(), it.content?.decodeHtml()?.trim().orEmpty(), it.done)
                }.filterNot { it.name.isEmpty() || it.id in TaskDividerIds },
                message = page.message?.decodeHtml()?.trim().orEmpty(),
            )
        }
    }

    override suspend fun applyTask(kind: TaskKind, userId: String, taskId: String): Outcome<String> =
        confirmed { core.exploreApi.applyTask(kind.code, userId, taskId) }

    override suspend fun checkInYears(userId: String): Outcome<List<String>> = call { core.exploreApi.dailyYears(userId) }

    override suspend fun checkInEvents(year: String): Outcome<List<CheckInEvent>> = call {
        val host = imageHost
        core.exploreApi.dailyEvents(year).map { events ->
            events.map { CheckInEvent(it.id, it.month.orEmpty().trim(), mediaUrl(host, it.image)) }
        }
    }

    override suspend fun officialArchive(albumId: String): Outcome<OfficialArchive> = call {
        core.exploreApi.albumArchive(albumId).map { archive ->
            OfficialArchive(archive.url.orEmpty(), archive.size.orEmpty(), archive.title?.decodeHtml()?.trim().orEmpty())
        }
    }.let { outcome -> if (outcome is Outcome.Ok && outcome.value.url.isBlank()) Outcome.Err("") else outcome }

    override suspend fun novelFavorites(page: Int): Outcome<Paged<NovelCard>> = call {
        val host = imageHost
        core.exploreApi.novelFavorites(page).map { result -> Paged(result.items.map { it.toNovelCard(host) }, result.total) }
    }

    override suspend fun toggleNovelFavorite(novelId: String): Outcome<String> =
        confirmed { core.exploreApi.toggleNovelFavorite(novelId) }

    override suspend fun likeArticle(articleId: String): Outcome<String> = confirmed { core.exploreApi.likeBlog(articleId) }

    private suspend fun albums(block: suspend () -> JmxResult<io.kazusa.jmcomic.core.api.AlbumPage>): Outcome<ComicPage> = call {
        ensureReady()
        val host = imageHost
        block().map { ComicPage(it.content.toCards(host), it.total).unblocked() }
    }

    private fun ComicPage.unblocked() = copy(comics = comics.withoutBlocked(blockedWords()))

    private fun HomeSection.unblocked(): HomeSection? =
        copy(comics = comics.withoutBlocked(blockedWords())).takeIf { it.comics.isNotEmpty() }

    /** Runs an action; a status other than missing or `ok` fails with the server message. */
    private suspend fun confirmed(block: suspend () -> JmxResult<io.kazusa.jmcomic.core.api.ActionResult>): Outcome<String> =
        when (val outcome = call(block = block)) {
            is Outcome.Err -> outcome
            is Outcome.Ok -> {
                val message = outcome.value.message?.decodeHtml()?.trim().orEmpty()
                val status = outcome.value.status?.trim()?.lowercase()
                if (status == null || status == "ok" || status == "success" || status == "200") Outcome.Ok(message) else Outcome.Err(message)
            }
        }

    /** Signs in again with saved credentials; returns true when the request may be retried. */
    var reauthenticate: (suspend () -> Boolean)? = null

    private suspend fun <T> call(
        retryOnAuth: Boolean = true,
        block: suspend () -> JmxResult<T>,
    ): Outcome<T> = withContext(Dispatchers.IO) {
        try {
            var result = block()
            if (retryOnAuth && result is JmxResult.Failure && result.error.isAuthFailure() && reauthenticate?.invoke() == true) {
                result = block()
            }
            when (result) {
                is JmxResult.Success -> Outcome.Ok(result.value)
                is JmxResult.Failure -> Outcome.Err(result.error.toUserMessage().userMessage)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Outcome.Err(error.message.orEmpty())
        }
    }

    private companion object {
        /** Week kinds left out of the menu. */
        val HiddenWeekKinds = setOf("hanman")

        /** Week kinds listed first, in this order. */
        val WeekKindOrder = listOf("manga", "another")

        val PagedSectionTypes = setOf("promote", "category_id", "not_in_category_id")
        const val ChapterCacheSize = 3
        const val ChapterTimeoutMillis = 15_000L
        const val DefaultShunt = "1"
        const val CommentStatus = "true"
        const val SectionPreviewSize = 60

        /** Task entries that only separate groups. */
        val TaskDividerIds = setOf("79", "236")
    }

    private fun HomePromoteSection.toHomeSection(index: Int, host: String): HomeSection? {
        val cards = content.toCards(host).take(SectionPreviewSize)
        if (cards.isEmpty()) return null
        val cleanTitle = title.orEmpty()
            .replace("→右滑看更多→", "")
            .replace("->右滑看更多->", "")
            .decodeHtml()
            .trim()
        val sectionId = id.ifBlank { null }
            ?: slug?.ifBlank { null }
            ?: filterValue?.ifBlank { null }
            ?: "section:$index:$cleanTitle"
        return HomeSection(id = sectionId, title = cleanTitle, comics = cards, source = this)
    }
}

private fun String.decodeHtml(): String = Html.fromHtml(this, Html.FROM_HTML_MODE_LEGACY).toString()

private fun List<AlbumSummary>.toCards(host: String): List<ComicCard> =
    filter { it.id.isNotBlank() }.distinctBy { it.id }.map { it.toCard(host) }

private fun AlbumSummary.toCard(host: String) = ComicCard(
    id = id,
    title = name?.decodeHtml()?.trim()?.ifBlank { null } ?: "JM$id",
    author = author?.trim().orEmpty(),
    coverUrl = ImageUrl.resolveAlbumCover(imageHost = host, albumId = id, rawImage = image),
)

private fun RelatedAlbum.toCard(host: String) = ComicCard(
    id = id,
    title = name?.decodeHtml()?.trim()?.ifBlank { null } ?: "JM$id",
    author = author?.trim().orEmpty(),
    coverUrl = ImageUrl.resolveAlbumCover(imageHost = host, albumId = id, rawImage = image),
)

private fun AlbumDetail.toDetail(host: String): ComicDetail {
    val chapters = series
        .filter { it.id.isNotBlank() }
        .distinctBy { it.id }
        .ifEmpty { listOf(io.kazusa.jmcomic.core.api.AlbumChapter(id = id, name = name, sort = "1")) }
        .mapIndexed { index, chapter ->
            ComicChapter(
                id = chapter.id,
                number = chapter.sort?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: (index + 1),
                name = chapter.name?.decodeHtml()?.trim()?.ifBlank { null },
            )
        }
    return ComicDetail(
        id = id,
        title = name?.decodeHtml()?.trim()?.ifBlank { null } ?: "JM$id",
        authors = authors.map { it.trim() }.filter { it.isNotEmpty() },
        description = description?.decodeHtml()?.trim().orEmpty(),
        coverUrl = ImageUrl.albumCover(host, id),
        pageCount = imageCount,
        views = totalViews,
        likes = likes,
        commentCount = commentTotal,
        tags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
        works = works.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
        actors = actors.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
        chapters = chapters,
        related = related.filter { it.id.isNotBlank() }.distinctBy { it.id }.map { it.toCard(host) },
        favorite = isFavorite == true,
        liked = liked == true,
    )
}

private fun UserProfile?.toAccount(host: String, fallbackName: String) = UserAccount(
    id = this?.id?.toString().orEmpty(),
    username = this?.username?.trim()?.ifBlank { null } ?: fallbackName,
    avatarUrl = this?.avatar?.let { avatarUrl(host, it) },
    level = this?.level,
    levelName = this?.levelName?.trim()?.ifBlank { null },
    exp = this?.currentLevelExp,
    nextLevelExp = this?.nextLevelExp,
    coins = this?.coin,
    favoriteCount = this?.currentFavoriteCount,
    favoriteLimit = this?.maxFavoriteCount,
)

/** Absolute avatar address; null for the default placeholder pictures. */
internal fun avatarUrl(host: String, photo: String): String? {
    val value = photo.trim()
    if (value.isEmpty() || value.contains("nopic", ignoreCase = true)) return null
    if (value.startsWith("http://") || value.startsWith("https://")) return value
    val base = host.trim().trimEnd('/').let { if (it.startsWith("http")) it else "https://$it" }
    return "$base/media/users/${value.trimStart('/')}"
}

/** Maps a check-in event; [today] is the day of month used to find today's record. */
internal fun DailyCheckInfo.toCheckIn(today: Int): DailyCheckIn? {
    val id = dailyId ?: return null
    val days = records.map { record ->
        DailyDay(
            label = record.date?.trim().orEmpty(),
            signed = record.signed == true,
            bonus = record.bonus == true,
        )
    }
    val todayRecord = days.firstOrNull { it.label.takeLastWhile(Char::isDigit).toIntOrNull() == today }
    return DailyCheckIn(
        dailyId = id.toString(),
        eventName = eventName?.trim().orEmpty(),
        progress = currentProgress?.trim()?.ifBlank { null },
        days = days,
        signedToday = todayRecord?.signed == true,
    )
}

private fun io.kazusa.jmcomic.core.api.CommentItem.toComment(fallbackId: String, host: String): AlbumComment = AlbumComment(
    id = id?.trim()?.ifBlank { null } ?: fallbackId,
    username = username?.decodeHtml()?.trim().orEmpty(),
    content = content?.decodeHtml()?.trim().orEmpty(),
    createdAt = createdAt?.trim().orEmpty(),
    likes = likes,
    replies = replies.mapIndexed { index, reply -> reply.toComment("$fallbackId-$index", host) },
    avatarUrl = photo?.let { avatarUrl(host, it) },
)

private fun io.kazusa.jmcomic.core.api.CreatorWork.toWorkCard(host: String) = CreatorWorkCard(
    id = id,
    title = title?.decodeHtml()?.trim()?.ifEmpty { null } ?: id,
    imageUrl = mediaUrl(host, image),
    author = author?.decodeHtml()?.trim().orEmpty(),
)

private fun io.kazusa.jmcomic.core.api.NovelSummary.toNovelCard(host: String) = NovelCard(
    id = id,
    title = name?.decodeHtml()?.trim()?.ifEmpty { null } ?: id,
    author = author?.trim().orEmpty(),
    coverUrl = mediaUrl(host, image),
    lastChapter = lastChapter?.decodeHtml()?.trim().orEmpty(),
)

private fun io.kazusa.jmcomic.core.api.BlogSummary.toArticleCard(host: String) = ArticleCard(
    id = id,
    title = title?.decodeHtml()?.trim()?.ifEmpty { null } ?: id,
    imageUrl = mediaUrl(host, image),
    date = date.orEmpty(),
    author = author?.trim().orEmpty(),
)

/** True for a rejected or expired session. */
internal fun JmxError.isAuthFailure(): Boolean = when (this) {
    is JmxError.Http -> code == 401
    is JmxError.Api -> code == 401 || message.contains("請先登入") || message.contains("请先登录")
    else -> false
}


private fun String?.decodeHtml(): String? = this?.let(::decodeHtmlEntities)

/** Minimal common replacement for android.text.Html.fromHtml used for API titles and messages. */
internal fun decodeHtmlEntities(input: String): String {
    val withoutTags = input.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), "")
    val numeric = Regex("&#(x?[0-9A-Fa-f]+);")
    val replacedNumeric = numeric.replace(withoutTags) { match ->
        val raw = match.groupValues[1]
        val code = if (raw.startsWith("x") || raw.startsWith("X")) raw.substring(1).toIntOrNull(16) else raw.toIntOrNull()
        if (code != null && code in 0..0x10FFFF) codePointString(code) else match.value
    }
    return replacedNumeric
        .replace("&nbsp;", " ")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
}

private fun codePointString(code: Int): String = if (code <= 0xFFFF) {
    code.toChar().toString()
} else {
    val value = code - 0x10000
    charArrayOf((0xD800 + (value ushr 10)).toChar(), (0xDC00 + (value and 0x3FF)).toChar()).concatToString()
}
