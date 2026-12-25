package io.kazusa.jmcomic.core.protocol

/**
 * @param cacheBuster 每次实际出网时附加 `t=<unix 秒>` 查询参数。
 *   官方客户端只对 /setting 这么做：这条响应会被中间层（CDN / 运营商缓存）缓住，
 *   而它同时承载了 API 版本号与图片主机，拿到旧值会连带整个会话都用错参数。
 *   该参数由 [io.kazusa.jmcomic.core.network.JmxHttpClient] 在构建 URL 时追加，
 *   不进入 ApiRequest.query，因此不影响并发去重键与本地响应缓存键
 *   （否则每秒一个新键，本地缓存对 setting 直接失效）。
 */
enum class ApiRoute(
    val path: String,
    val method: HttpMethod = HttpMethod.Get,
    val encryptedJson: Boolean = true,
    val tokenSecret: String = JmxProtocolConstants.AppTokenSecret,
    val cacheBuster: Boolean = false
) {
    Setting("/setting", cacheBuster = true),
    Login("/login", method = HttpMethod.Post),
    Album("/album"),
    Chapter("/chapter"),
    Search("/search"),
    CategoriesFilter("/categories/filter"),
    Favorite("/favorite"),
    FavoriteAction("/favorite", method = HttpMethod.Post),
    FavoriteFolderAction("/favorite_folder", method = HttpMethod.Post),
    Like("/like", method = HttpMethod.Post),
    Promote("/promote"),
    PromoteList("/promote_list"),
    Week("/week"),
    WeekFilter("/week/filter"),
    Forum("/forum"),
    Comment("/comment", method = HttpMethod.Post),
    Daily("/daily"),
    DailyCheck("/daily_chk", method = HttpMethod.Post),
    WatchList("/watch_list"),
    /** 删除单条观看记录。与 GET 列表同一路径，方法为 POST。 */
    WatchListAction("/watch_list", method = HttpMethod.Post),
    TagsFavorite("/tags_favorite"),
    TagsFavoriteUpdate("/tags_favorite_update", method = HttpMethod.Post),
    Notifications("/notifications"),
    NotificationsAction("/notifications", method = HttpMethod.Post),
    NotificationsUnread("/notifications/unreadCount"),
    HotTags("/hot_tags"),
    Latest("/latest"),
    RandomRecommend("/random_recommend"),
    Serialization("/serialization"),
    SerTracking("/album_sertracking"),
    SerTrackingToggle("/album_sertracking", method = HttpMethod.Post),
    TrackingList("/album_tracking", method = HttpMethod.Post),
    CommentDelete("/comment_delete", method = HttpMethod.Post),
    TagBlock("/tag_block"),
    TagBlockSave("/tag_block", method = HttpMethod.Post),
    CreatorAuthor("/creator_author"),
    CreatorWork("/creator_work"),
    CreatorAuthorWork("/creator_author_work"),
    CreatorWorkInfo("/creator_work_info"),
    CreatorWorkInfoDetail("/creator_work_info_detail"),
    Novels("/novels"),
    Novel("/novel"),
    NovelChapters("/novelchapters"),
    NovelSearch("/search_novels"),
    NovelFavorites("/novel_favorites"),
    NovelFavoriteAction("/novel_favorites", method = HttpMethod.Post),
    Blogs("/blogs"),
    Blog("/blog"),
    Register("/register", method = HttpMethod.Post),
    RegisterConfirm("/confirm", method = HttpMethod.Post),
    Forgot("/forgot", method = HttpMethod.Post),
    Tasks("/tasks"),
    TasksAction("/tasks", method = HttpMethod.Post),
    DailyList("/daily_list"),
    DailyListFilter("/daily_list/filter", method = HttpMethod.Post),
    AlbumDownload("/album_download_2"),
    ChapterViewTemplate(
        path = "/chapter_view_template",
        encryptedJson = false,
        tokenSecret = JmxProtocolConstants.ChapterTokenSecret
    )
}

enum class HttpMethod {
    Get,
    Post
}
