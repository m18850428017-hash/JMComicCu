package com.jmcomiccu.comic

import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime

import io.kazusa.jmcomic.core.api.HomePromoteSection
import io.kazusa.jmcomic.core.image.ImagePlan
import kotlinx.coroutines.delay
import java.time.LocalDate

/** Generated comic data for layout checks; covers and pages use the `demo://` scheme of [DemoImageFetcher]. */
class DemoComicSource : ComicService {
    private val favoriteIds = linkedSetOf<String>()
    private val likedIds = mutableSetOf<String>()
    private val folders = mutableListOf(FavoriteFolder("1", "示例收藏夹"))
    private var nextFolderId = 2
    private val favoriteFolderOf = mutableMapOf<String, String>()
    private val madeUpDays = mutableSetOf<LocalDate>()
    private val postedComments = mutableMapOf<String, MutableList<AlbumComment>>()
    private var postedCount = 0
    private val favoriteTags = linkedSetOf("示例", "长篇")
    private val readNotifications = mutableSetOf<String>()
    private val watchedIds = (0 until 30).map { (FirstId + it * 37).toString() }.toMutableList()
    private var signedToday = false
    private var apiManual: String? = null
    private var shunt: String? = null
    private val apiLatency = mutableMapOf<String, Long?>()

    override suspend fun homeSections(): Outcome<List<HomeSection>> {
        delay(LoadDelayMillis)
        val sections = SectionTitles.mapIndexed { index, title ->
            HomeSection(
                id = "demo-section-$index",
                title = title,
                comics = (0 until SectionSize).map { card(FirstId + index * SectionSize + it) },
                source = HomePromoteSection(
                    id = "demo-section-$index",
                    title = title,
                    slug = null,
                    type = "promote",
                    filterValue = null,
                    content = emptyList(),
                    raw = emptyMap(),
                ),
            )
        }
        return Outcome.Ok(sections)
    }

    override suspend fun sectionPage(section: HomeSection, page: Int): Outcome<ComicPage> =
        page(seed = section.id.hashCode(), page = page, pages = 3)

    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> =
        page(seed = "$category|$order|$time".hashCode(), page = page, pages = 5)

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> =
        if (query.equals(EmptyQuery, ignoreCase = true)) {
            delay(LoadDelayMillis)
            Outcome.Ok(ComicPage(emptyList(), 0))
        } else {
            page(seed = "$query|$order".hashCode(), page = page, pages = 2)
        }

    private val startedAt = platformCurrentTimeMillis()

    /** Chapters added since start for even ids: one per [DemoUpdateMillis]. */
    private fun extraChapters(id: Int): Int =
        if (id % 2 == 0) ((platformCurrentTimeMillis() - startedAt) / DemoUpdateMillis).toInt().coerceAtMost(MaxExtraChapters) else 0

    override suspend fun detail(albumId: String): Outcome<ComicDetail> {
        delay(LoadDelayMillis)
        val id = albumId.toIntOrNull() ?: return Outcome.Err("")
        val single = id % 3 == 0
        val chapters = if (single) {
            listOf(ComicChapter(id = albumId, number = 1, name = titleOf(id)))
        } else {
            (1..ChapterCount + extraChapters(id)).map { number ->
                ComicChapter(
                    id = "$albumId-$number",
                    number = number,
                    name = if (number % 7 == 0) "${titleOf(id)} 第${number}话" else null,
                )
            }
        }
        return Outcome.Ok(
            ComicDetail(
                id = albumId,
                title = titleOf(id),
                authors = listOf(AuthorNames[id % AuthorNames.size]),
                description = Description,
                coverUrl = coverUrl(id),
                pageCount = if (single) PageCount else PageCount * ChapterCount,
                views = 12_000 + id % 9_000,
                likes = 800 + id % 700,
                commentCount = id % 120,
                tags = TagNames.shuffled(kotlin.random.Random(id)).take(5),
                works = emptyList(),
                actors = emptyList(),
                chapters = chapters,
                related = (1..8).map { card(id + it * 7) },
                favorite = albumId in favoriteIds,
                liked = albumId in likedIds,
            ),
        )
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> {
        delay(LoadDelayMillis)
        val pages = (0 until PageCount).map { index ->
            val height = PageHeights[index % PageHeights.size]
            val url = "demo://page/$chapterId/$index?w=$PageWidth&h=$height"
            ReaderPage(
                index = index,
                url = url,
                plan = ImagePlan(
                    sourceUrl = url,
                    albumId = 0,
                    scrambleId = 0,
                    filename = "$index",
                    extension = "png",
                    displayFilename = "$index.png",
                    isGif = false,
                    segmentCount = 1,
                    cacheKey = "demo:$chapterId:$index",
                ),
                headers = emptyMap(),
            )
        }
        return Outcome.Ok(ReaderChapter(chapterId, pages))
    }

    override suspend fun login(username: String, password: String): Outcome<UserAccount> {
        delay(LoadDelayMillis * 2)
        if (password == WrongPassword) return Outcome.Err(WrongPasswordMessage)
        return Outcome.Ok(
            UserAccount(
                id = "10086",
                username = username.trim(),
                level = 3,
                levelName = "示例等级",
                exp = 420,
                nextLevelExp = 1000,
                coins = 1280,
                favoriteCount = favoriteIds.size,
                favoriteLimit = 400,
            ),
        )
    }

    override fun logout() = Unit

    override suspend fun favorites(page: Int, order: FavoriteOrder, folderId: String): Outcome<FavoritesPage> {
        delay(LoadDelayMillis)
        val all = if (order == FavoriteOrder.Added) favoriteIds.toList().asReversed() else favoriteIds.sortedDescending()
        val ids = if (folderId.isEmpty()) all else all.filter { favoriteFolderOf[it] == folderId }
        val slice = ids.drop((page - 1) * PageSize).take(PageSize)
        return Outcome.Ok(FavoritesPage(ComicPage(slice.map { card(it.toInt()) }, ids.size), folders.toList()))
    }

    override suspend fun toggleFavorite(albumId: String, current: Boolean): Outcome<Boolean> {
        delay(LoadDelayMillis / 2)
        val added = albumId !in favoriteIds
        if (added) favoriteIds += albumId else favoriteIds -= albumId
        if (!added) favoriteFolderOf -= albumId
        return Outcome.Ok(added)
    }

    override suspend fun addFolder(name: String): Outcome<Unit> {
        delay(LoadDelayMillis / 2)
        if (folders.any { it.name == name.trim() }) return Outcome.Err("资料夹已存在（演示数据）")
        folders += FavoriteFolder((nextFolderId++).toString(), name.trim())
        return Outcome.Ok(Unit)
    }

    override suspend fun renameFolder(folderId: String, name: String): Outcome<Unit> {
        delay(LoadDelayMillis / 2)
        val index = folders.indexOfFirst { it.id == folderId }
        if (index < 0) return Outcome.Err("")
        folders[index] = folders[index].copy(name = name.trim())
        return Outcome.Ok(Unit)
    }

    override suspend fun deleteFolder(folderId: String): Outcome<Unit> {
        delay(LoadDelayMillis / 2)
        folders.removeAll { it.id == folderId }
        favoriteFolderOf.entries.removeAll { it.value == folderId }
        return Outcome.Ok(Unit)
    }

    override suspend fun moveToFolder(albumIds: List<String>, folderId: String): Outcome<Unit> {
        delay(LoadDelayMillis / 2)
        albumIds.filter { it in favoriteIds }.forEach { favoriteFolderOf[it] = folderId }
        return Outcome.Ok(Unit)
    }

    override suspend fun like(albumId: String): Outcome<Unit> {
        delay(LoadDelayMillis / 2)
        likedIds += albumId
        return Outcome.Ok(Unit)
    }

    override suspend fun watchHistory(page: Int): Outcome<ComicPage> {
        delay(LoadDelayMillis)
        val slice = watchedIds.drop((page - 1) * PageSize).take(PageSize)
        return Outcome.Ok(ComicPage(slice.map { card(it.toInt()) }, watchedIds.size))
    }

    override suspend fun deleteWatchHistory(albumId: String): Outcome<Unit> {
        delay(LoadDelayMillis / 2)
        watchedIds -= albumId
        return Outcome.Ok(Unit)
    }

    override suspend fun dailyCheckIn(userId: String): Outcome<DailyCheckIn?> {
        delay(LoadDelayMillis)
        val today = LocalDate.now()
        val days = (1..today.lengthOfMonth()).map { day ->
            val date = today.withDayOfMonth(day)
            DailyDay(
                label = day.toString(),
                signed = when {
                    date == today -> signedToday
                    date > today -> false
                    else -> day % 3 != 0 || date in madeUpDays
                },
                bonus = day % 7 == 0,
            )
        }
        return Outcome.Ok(
            DailyCheckIn(
                dailyId = "demo-daily",
                eventName = "示例签到活动",
                progress = "${days.count { it.signed } * 100 / days.size}%",
                days = days,
                signedToday = signedToday,
            ),
        )
    }

    override suspend fun checkIn(userId: String, dailyId: String): Outcome<String> {
        delay(LoadDelayMillis)
        if (signedToday) return Outcome.Err("今天已经签到过了")
        signedToday = true
        return Outcome.Ok("签到成功，获得 10 金币")
    }

    override suspend fun makeUpCheckIn(userId: String, dailyId: String, date: LocalDate): Outcome<String> {
        delay(LoadDelayMillis)
        if (date >= LocalDate.now()) return Outcome.Err("只能补签以前的日期（演示数据）")
        if (!madeUpDays.add(date)) return Outcome.Err("这天已经签到过了（演示数据）")
        return Outcome.Ok("补签成功，扣除 50 金币（演示数据）")
    }

    override suspend fun comments(albumId: String, page: Int): Outcome<CommentPage> {
        delay(LoadDelayMillis)
        val posted = postedComments[albumId].orEmpty()
        val generated = (albumId.toIntOrNull() ?: 0) % 120
        val total = posted.size + generated
        val all = posted + (0 until generated).map { generatedComment(albumId, it) }
        return Outcome.Ok(CommentPage(all.drop((page - 1) * CommentPageSize).take(CommentPageSize), total))
    }

    override suspend fun postComment(albumId: String, text: String, replyTo: String?): Outcome<String> {
        delay(LoadDelayMillis)
        val comment = AlbumComment(
            id = "demo-posted-${postedCount++}",
            username = "演示用户",
            content = text.trim(),
            createdAt = "刚刚",
            likes = 0,
            replies = emptyList(),
        )
        val list = postedComments.getOrPut(albumId) { mutableListOf() }
        if (replyTo == null) {
            list.add(0, comment)
        } else {
            val index = list.indexOfFirst { it.id == replyTo }
            if (index >= 0) list[index] = list[index].copy(replies = list[index].replies + comment) else list.add(0, comment)
        }
        return Outcome.Ok("评论成功（演示数据）")
    }

    override suspend fun tagFavorites(): Outcome<List<String>> {
        delay(LoadDelayMillis)
        return Outcome.Ok(favoriteTags.toList())
    }

    override suspend fun updateTagFavorites(tags: List<String>, add: Boolean): Outcome<Unit> {
        delay(LoadDelayMillis / 2)
        if (add) favoriteTags += tags else favoriteTags -= tags.toSet()
        return Outcome.Ok(Unit)
    }

    override suspend fun notifications(kind: NotificationKind, page: Int): Outcome<NotificationPage> {
        delay(LoadDelayMillis)
        val all = demoNotifications.filter { kind == NotificationKind.All || it.first == kind }.map { (_, item) ->
            item.copy(read = item.id in readNotifications)
        }
        return Outcome.Ok(NotificationPage(all.drop((page - 1) * PageSize).take(PageSize), all.size))
    }

    override suspend fun markNotificationRead(id: String): Outcome<Unit> {
        delay(LoadDelayMillis / 4)
        readNotifications += id
        return Outcome.Ok(Unit)
    }

    private fun generatedComment(albumId: String, index: Int): AlbumComment = AlbumComment(
        id = "demo-$albumId-$index",
        username = CommentUsers[index % CommentUsers.size],
        content = CommentLines[index % CommentLines.size],
        createdAt = LocalDate.now().minusDays(index.toLong() / 3).toString(),
        likes = (index * 7) % 40,
        replies = if (index % 4 == 1) {
            listOf(
                AlbumComment("demo-$albumId-$index-r", CommentUsers[(index + 1) % CommentUsers.size], "同意楼上（演示回复）", "", 1, emptyList()),
            )
        } else {
            emptyList()
        },
    )

    override suspend fun lines(): Outcome<LineState> {
        delay(LoadDelayMillis)
        return Outcome.Ok(
            LineState(
                apiManual = apiManual,
                apiCurrent = apiManual ?: apiLatency.entries.filter { it.value != null }.minByOrNull { it.value!! }?.key ?: DemoApiHosts.first(),
                apiHosts = DemoApiHosts.map { LineHost(it, apiLatency[it], apiLatency[it] != null || it !in apiLatency) },
                shunt = shunt,
                shunts = DemoShunts,
                imageCurrent = shunt?.let { "img$it.demo.invalid" } ?: "img1.demo.invalid",
            ),
        )
    }

    override suspend fun probeApiHosts(): List<LineProbe> {
        delay(ProbeDelayMillis)
        DemoApiHosts.forEachIndexed { index, host ->
            apiLatency[host] = if (index == DemoApiHosts.lastIndex) null else (80L..900L).random()
        }
        return DemoApiHosts.map { LineProbe(it, apiLatency[it]) }
    }

    override fun useApiHost(host: String?): Outcome<Unit> {
        apiManual = host
        return Outcome.Ok(Unit)
    }

    override suspend fun useShunt(id: String?): Outcome<Unit> {
        delay(LoadDelayMillis)
        shunt = id
        return Outcome.Ok(Unit)
    }

    private val trackedIds = linkedSetOf((FirstId + 2).toString(), (FirstId + 8).toString())
    private val blockedTags = mutableSetOf("测试")
    private val wornTasks = mutableMapOf<TaskKind, String>()
    private val favoriteNovels = linkedSetOf("n2")
    private val likedArticles = mutableSetOf<String>()

    override suspend fun hotTags(): Outcome<List<String>> {
        delay(LoadDelayMillis)
        return Outcome.Ok(TagNames + listOf("热门示例", "演示标签"))
    }

    override suspend fun latest(page: Int): Outcome<ComicPage> = page(seed = 11, page = page, pages = 4)

    override suspend fun randomRecommend(): Outcome<ComicPage> {
        delay(LoadDelayMillis)
        val start = FirstId + kotlin.random.Random.nextInt(0, 3_000)
        return Outcome.Ok(ComicPage((0 until 12).map { card(start + it * 13) }, null))
    }

    override suspend fun weekMenu(): Outcome<WeekMenu> {
        delay(LoadDelayMillis)
        return Outcome.Ok(
            WeekMenu(
                issues = (0 until 6).map { WeekOption("w$it", "第 ${48 - it} 周（演示）") },
                kinds = listOf(WeekOption("manga", "日漫"), WeekOption("hanman", "韩漫"), WeekOption("another", "其他")),
            ),
        )
    }

    override suspend fun weekComics(issueId: String, kindId: String, page: Int): Outcome<ComicPage> =
        page(seed = "$issueId|$kindId".hashCode(), page = page, pages = 1)

    override suspend fun serials(day: Int, page: Int): Outcome<ComicPage> = page(seed = 300 + day * 41, page = page, pages = 2)

    override suspend fun creators(page: Int, query: String): Outcome<Paged<Creator>> {
        delay(LoadDelayMillis)
        if (page > 2) return Outcome.Ok(Paged(emptyList(), 30))
        val all = (0 until 30).map { index ->
            Creator(
                id = "c$index",
                name = "示例创作者 ${index + 1}",
                avatarUrl = coverUrl(FirstId + 900 + index),
                coverUrl = coverUrl(FirstId + 950 + index),
                updated = "2026-12-0${index % 7 + 1}",
            )
        }.filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
        return Outcome.Ok(Paged(all.drop((page - 1) * 15).take(15), all.size))
    }

    override suspend fun creatorWorks(page: Int, query: String): Outcome<Paged<CreatorWorkCard>> {
        delay(LoadDelayMillis)
        if (page > 2) return Outcome.Ok(Paged(emptyList(), 40))
        val all = (0 until 40).map { demoWork(it) }.filter { query.isBlank() || it.title.contains(query, ignoreCase = true) }
        return Outcome.Ok(Paged(all.drop((page - 1) * 20).take(20), all.size))
    }

    override suspend fun authorWorks(authorId: String): Outcome<List<CreatorWorkCard>> {
        delay(LoadDelayMillis)
        val seed = authorId.removePrefix("c").toIntOrNull() ?: 0
        return Outcome.Ok((0 until 6).map { demoWork(seed * 3 + it) })
    }

    override suspend fun creatorWork(workId: String): Outcome<CreatorWorkView> {
        delay(LoadDelayMillis)
        val index = workId.removePrefix("cw").toIntOrNull() ?: 0
        val work = demoWork(index)
        return Outcome.Ok(
            CreatorWorkView(
                id = work.id,
                title = work.title,
                text = "这是演示创作者作品的说明文字，内容不来自任何服务器。",
                images = (0 until 4).map { "demo://page/$workId/$it?w=$PageWidth&h=${PageHeights[it % PageHeights.size]}" },
                related = (1..6).map { demoWork(index + it) },
            ),
        )
    }

    override suspend fun novels(page: Int, order: String): Outcome<Paged<NovelCard>> {
        delay(LoadDelayMillis)
        if (page > 2) return Outcome.Ok(Paged(emptyList(), 36))
        val offset = if (order.isBlank()) 0 else 5
        return Outcome.Ok(Paged((0 until 18).map { demoNovel((page - 1) * 18 + it + offset) }, 36))
    }

    override suspend fun searchNovels(query: String, page: Int): Outcome<Paged<NovelCard>> {
        delay(LoadDelayMillis)
        if (page > 1) return Outcome.Ok(Paged(emptyList(), 6))
        return Outcome.Ok(Paged((0 until 6).map { demoNovel(query.hashCode().and(0xFF) + it) }, 6))
    }

    override suspend fun novel(novelId: String): Outcome<NovelInfo> {
        delay(LoadDelayMillis)
        val index = novelId.removePrefix("n").toIntOrNull() ?: 0
        val card = demoNovel(index)
        return Outcome.Ok(
            NovelInfo(
                id = card.id,
                title = card.title,
                author = card.author,
                coverUrl = card.coverUrl,
                description = "这是演示小说的简介，内容不来自任何服务器。\n第二段用来检查多段文字的排版。",
                tags = TagNames.shuffled(kotlin.random.Random(index)).take(4),
                views = 3_000 + index * 17,
                likes = 120 + index,
                updated = "2026-12-0${index % 7 + 1}",
                status = if (index % 2 == 0) "连载中" else "已完结",
                chapters = (1..12).map { NovelChapterItem("${card.id}-$it", "第 $it 章 演示章节", it == 12) },
                related = (1..6).map { demoNovel(index + it) },
            ),
        )
    }

    override suspend fun novelChapter(chapterId: String): Outcome<NovelText> {
        delay(LoadDelayMillis)
        val number = chapterId.substringAfterLast('-').toIntOrNull() ?: 1
        val paragraphs = (1..18).map { line ->
            "第 $number 章第 $line 段。这是演示小说正文，用来检查阅读页的字号、行距和翻页效果，内容不来自任何服务器。"
        }
        return Outcome.Ok(NovelText("第 $number 章 演示章节", paragraphs))
    }

    override suspend fun articles(page: Int, type: String): Outcome<Paged<ArticleCard>> {
        delay(LoadDelayMillis)
        if (page > 2) return Outcome.Ok(Paged(emptyList(), 24))
        return Outcome.Ok(Paged((0 until 12).map { demoArticle((page - 1) * 12 + it) }, 24))
    }

    override suspend fun article(articleId: String): Outcome<ArticleInfo> {
        delay(LoadDelayMillis)
        val index = articleId.removePrefix("b").toIntOrNull() ?: 0
        val card = demoArticle(index)
        return Outcome.Ok(
            ArticleInfo(
                id = card.id,
                title = card.title,
                paragraphs = (1..6).map { "这是演示文章的第 $it 段，用来检查正文排版，内容不来自任何服务器。" },
                images = listOf("demo://page/${card.id}/0?w=$PageWidth&h=900"),
                tags = TagNames.take(3),
                likes = 40 + index + if (card.id in likedArticles) 1 else 0,
                liked = card.id in likedArticles,
                relatedComics = (1..6).map { card(FirstId + 400 + index + it) },
                relatedArticles = (1..4).map { demoArticle(index + it) },
            ),
        )
    }

    override suspend fun trackedComics(page: Int): Outcome<Paged<TrackedComic>> {
        delay(LoadDelayMillis)
        if (page > 1) return Outcome.Ok(Paged(emptyList(), trackedIds.size))
        val now = platformCurrentTimeMillis() / 1000
        val items = trackedIds.mapIndexed { index, id ->
            TrackedComic(card(id.toInt()), now - index * 2 * 86_400L)
        }
        return Outcome.Ok(Paged(items, items.size))
    }

    override suspend fun toggleTracking(albumId: String): Outcome<String> {
        delay(LoadDelayMillis)
        return if (trackedIds.remove(albumId)) {
            Outcome.Ok("已取消追更（演示数据）")
        } else {
            trackedIds.add(albumId)
            Outcome.Ok("已追更（演示数据）")
        }
    }

    override suspend fun unreadCount(): Outcome<Int> = Outcome.Ok(demoNotifications.count { !it.second.read && it.second.id !in readNotifications })

    override suspend fun deleteComment(commentId: String, albumId: String): Outcome<String> {
        delay(LoadDelayMillis)
        val removed = postedComments[albumId]?.removeAll { it.id == commentId } == true
        return if (removed) Outcome.Ok("评论已删除（演示数据）") else Outcome.Err("只能删除自己的评论（演示数据）")
    }

    override suspend fun tagBlock(): Outcome<TagBlockState> {
        delay(LoadDelayMillis)
        return Outcome.Ok(
            TagBlockState(
                tags = (TagNames + blockedTags.filterNot { it in TagNames }).map { BlockTagItem(it, it in blockedTags) },
                editable = true,
                unlocked = true,
                level = 8,
                lockReason = null,
                nextEditableAt = null,
            ),
        )
    }

    override suspend fun saveTagBlock(tags: List<String>): Outcome<String> {
        delay(LoadDelayMillis)
        blockedTags.clear()
        blockedTags.addAll(tags)
        return Outcome.Ok("已保存屏蔽标签（演示数据）")
    }

    override suspend fun register(username: String, email: String, password: String, gender: String): Outcome<String> {
        delay(LoadDelayMillis)
        return Outcome.Ok("验证码已发送到 $email（演示数据，未真正发送）")
    }

    override suspend fun confirmRegister(username: String, code: String): Outcome<String> {
        delay(LoadDelayMillis)
        return if (code == "000000") Outcome.Err("验证码错误（演示数据）") else Outcome.Ok("注册成功，请登录（演示数据）")
    }

    override suspend fun forgotPassword(email: String): Outcome<String> {
        delay(LoadDelayMillis)
        return Outcome.Ok("重设密码邮件已发送（演示数据，未真正发送）")
    }

    override suspend fun tasks(kind: TaskKind): Outcome<TaskList> {
        delay(LoadDelayMillis)
        val names = when (kind) {
            TaskKind.Title -> listOf("新手读者", "收藏达人", "评论家")
            TaskKind.Badge -> listOf("签到徽章", "连续阅读徽章", "早期用户徽章")
            TaskKind.Coin -> listOf("每日阅读 10 话", "发表 3 条评论", "连续签到 7 天")
            TaskKind.Exp -> listOf("阅读一本漫画", "收藏一本漫画", "完成签到")
        }
        val tasks = names.mapIndexed { index, name ->
            val id = "${kind.code}$index"
            AccountTask(id, name, "演示任务说明：$name", done = index == 0 || wornTasks[kind] == id)
        }
        return Outcome.Ok(TaskList(tasks, "演示数据，不来自任何服务器"))
    }

    override suspend fun applyTask(kind: TaskKind, userId: String, taskId: String): Outcome<String> {
        delay(LoadDelayMillis)
        wornTasks[kind] = taskId
        return Outcome.Ok("已佩戴（演示数据）")
    }

    override suspend fun checkInYears(userId: String): Outcome<List<String>> = Outcome.Ok(listOf("2025", "2026"))

    override suspend fun checkInEvents(year: String): Outcome<List<CheckInEvent>> {
        delay(LoadDelayMillis)
        return Outcome.Ok(
            (1..6).map { CheckInEvent("$year-$it", "${12 - it}", if (it % 3 == 0) null else coverUrl(FirstId + 700 + it)) },
        )
    }

    override suspend fun officialArchive(albumId: String): Outcome<OfficialArchive> {
        delay(LoadDelayMillis)
        return Outcome.Err("演示数据没有官方打包下载")
    }

    override suspend fun novelFavorites(page: Int): Outcome<Paged<NovelCard>> {
        delay(LoadDelayMillis)
        if (page > 1) return Outcome.Ok(Paged(emptyList(), favoriteNovels.size))
        return Outcome.Ok(Paged(favoriteNovels.map { demoNovel(it.removePrefix("n").toIntOrNull() ?: 0) }, favoriteNovels.size))
    }

    override suspend fun toggleNovelFavorite(novelId: String): Outcome<String> {
        delay(LoadDelayMillis)
        return if (favoriteNovels.remove(novelId)) {
            Outcome.Ok("已取消收藏（演示数据）")
        } else {
            favoriteNovels.add(novelId)
            Outcome.Ok("已收藏（演示数据）")
        }
    }

    override suspend fun likeArticle(articleId: String): Outcome<String> {
        delay(LoadDelayMillis)
        likedArticles.add(articleId)
        return Outcome.Ok("已点赞（演示数据）")
    }

    private fun demoWork(index: Int) = CreatorWorkCard(
        id = "cw$index",
        title = "示例创作 ${index + 1}",
        imageUrl = coverUrl(FirstId + 1_200 + index),
        author = "示例创作者 ${index % 30 + 1}",
    )

    private fun demoNovel(index: Int) = NovelCard(
        id = "n$index",
        title = "示例小说 ${index + 1}",
        author = AuthorNames[index % AuthorNames.size],
        coverUrl = coverUrl(FirstId + 1_500 + index),
        lastChapter = "第 12 章 演示章节",
    )

    private fun demoArticle(index: Int) = ArticleCard(
        id = "b$index",
        title = "示例文章 ${index + 1}：用来检查标题换行的一段较长文字",
        imageUrl = coverUrl(FirstId + 1_800 + index),
        date = "2026-11-${(index % 28 + 1).toString().padStart(2, '0')}",
        author = "示例作者",
    )

    private suspend fun page(seed: Int, page: Int, pages: Int): Outcome<ComicPage> {
        delay(LoadDelayMillis)
        if (page > pages) return Outcome.Ok(ComicPage(emptyList(), pages * PageSize))
        val base = FirstId + (seed and 0xFFF) + (page - 1) * PageSize
        return Outcome.Ok(ComicPage((0 until PageSize).map { card(base + it) }, pages * PageSize))
    }

    private fun card(id: Int) = ComicCard(
        id = id.toString(),
        title = titleOf(id),
        author = AuthorNames[id % AuthorNames.size],
        coverUrl = coverUrl(id),
    )

    private fun titleOf(id: Int): String = "${TitleWords[id % TitleWords.size]} ${id % 100 + 1}"

    private fun coverUrl(id: Int) = "demo://cover/$id"

    private companion object {
        const val LoadDelayMillis = 400L
        const val ProbeDelayMillis = 1_200L
        val DemoApiHosts = listOf("api1.demo.invalid", "api2.demo.invalid", "api3.demo.invalid", "api4.demo.invalid")
        val DemoShunts = (1..4).map { ImageShunt(it.toString(), "图源 $it") }
        const val FirstId = 100_000
        const val SectionSize = 12
        const val PageSize = 24
        const val CommentPageSize = 20
        const val ChapterCount = 29
        const val DemoUpdateMillis = 60_000L
        const val MaxExtraChapters = 20
        const val PageCount = 24
        const val PageWidth = 900
        const val EmptyQuery = "empty"
        const val WrongPassword = "wrong"
        const val WrongPasswordMessage = "用户名或密码错误（演示数据）"
        val PageHeights = listOf(1300, 1300, 2100, 1300, 900, 1600)
        val SectionTitles = listOf("最新上架", "本周热门", "C108推荐本本", "长篇连载", "单行本精选")
        val TitleWords = listOf(
            "示例作品",
            "这是一个用来测试两行换行与省略效果的较长示例标题",
            "布局测试",
            "Sample Title",
            "演示漫画",
        )
        val CommentUsers = listOf("示例读者 A", "示例读者 B", "Demo Reader", "测试用户")
        val CommentLines = listOf(
            "这是一条演示评论。",
            "这是一条较长的演示评论，用来检查多行评论的换行效果，以及评论卡片在内容较多时的排版是否正常。",
            "Sample comment text.",
            "演示数据，不来自任何服务器。",
        )
        val demoNotifications = listOf(
            NotificationKind.Follow to SiteNotification("n1", "追踪的作品更新了", "示例作品 1 更新到第 30 话", "2026-12-06", false, "100002"),
            NotificationKind.Site to SiteNotification("n2", "站内公告", "这是一条演示公告，用来检查长文本的显示效果。内容不来自任何服务器。", "2026-12-05", false, null),
            NotificationKind.Follow to SiteNotification("n3", "追踪的作品更新了", "布局测试 3 更新到第 12 话", "2026-12-01", true, "100004"),
        )
        val AuthorNames = listOf("示例作者 A", "示例作者 B", "Demo Author", "测试社团")
        val TagNames = listOf("示例", "测试", "长篇", "短篇", "彩色", "黑白", "连载中", "已完结", "中文", "日文")
        const val Description = "这是演示数据生成的简介，用来检查多行文本、展开与收起的效果。" +
            "内容不来自任何服务器。第二句用来把简介撑到四行以上，以便查看省略号和点击展开后的完整排版。" +
            "第三句继续补充长度。"
    }
}
