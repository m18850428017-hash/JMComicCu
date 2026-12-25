package com.jmcomiccu.feature.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.ArticleCard
import com.jmcomiccu.comic.ArticleInfo
import com.jmcomiccu.comic.ExploreSource
import com.jmcomiccu.comic.ListPager
import com.jmcomiccu.comic.ListState
import com.jmcomiccu.comic.MemberSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.jmcomiccu.feature.account.appAccount
import com.jmcomiccu.feature.comic.ComicRowTile
import com.jmcomiccu.feature.comic.TagFlow
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.LikeSelected

/** Article groups and their type codes. */
private val ArticleTypes = listOf(R.string.articles_chat to "dinner", R.string.articles_guides to "raiders")

/** Articles of the selected group. */
class ArticlesViewModel(private val explore: ExploreSource) : MessageViewModel() {
    private val mutableTab = MutableStateFlow(0)
    private val pager = ListPager(viewModelScope, ArticleCard::id) { page -> explore.articles(page, ArticleTypes[mutableTab.value].second) }

    val tab: StateFlow<Int> = mutableTab.asStateFlow()
    val list: StateFlow<ListState<ArticleCard>> = pager.state

    init {
        pager.refresh()
    }

    fun selectTab(index: Int) {
        if (index == mutableTab.value) return
        mutableTab.value = index
        pager.refresh(clear = true)
    }

    fun loadMore() = pager.loadMore()
    fun retry() = pager.retry()
}

/** Article list. */
@Composable
fun ArticlesScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel { ArticlesViewModel(explore) }
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val list by viewModel.list.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    ListLoadMoreEffect(listState, viewModel::loadMore)
    ZeroPageFrame(title = stringResource(R.string.articles_title), onBack = onBack) { padding ->
        LazyColumn(state = listState, contentPadding = listPadding(padding)) {
            item(key = "tabs") {
                TabRow(
                    tabs = ArticleTypes.map { stringResource(it.first) },
                    selectedTabIndex = tab,
                    onTabSelected = viewModel::selectTab,
                    modifier = Modifier.padding(vertical = 6.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                )
            }
            pagedItems(list, key = { it.id }, onRetry = viewModel::retry) { article ->
                ArticleRow(article, onClick = { onNavigate(AppRoute.Article(article.id)) })
            }
        }
    }
}

@Composable
private fun ArticleRow(article: ArticleCard, onClick: () -> Unit) {
    MediaRow(
        title = article.title,
        imageUrl = article.imageUrl,
        imageWidth = 96.dp,
        imageRatio = 4f / 3f,
        subtitle = article.author,
        caption = article.date,
        onClick = onClick,
    )
}

/** Article details and the like action. */
class ArticleViewModel(
    private val explore: ExploreSource,
    private val member: MemberSource,
    private val articleId: String,
) : MessageViewModel() {
    private val mutable = MutableStateFlow<Loadable<ArticleInfo>>(Loadable.Loading)

    val state: StateFlow<Loadable<ArticleInfo>> = mutable.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        mutable.value = Loadable.Loading
        viewModelScope.launch {
            mutable.value = when (val outcome = explore.article(articleId)) {
                is Outcome.Ok -> Loadable.Ready(outcome.value)
                is Outcome.Err -> Loadable.Failed(outcome.message)
            }
        }
    }

    fun like() {
        val current = (mutable.value as? Loadable.Ready)?.value ?: return
        if (current.liked) return
        viewModelScope.launch {
            val outcome = member.likeArticle(articleId)
            report(outcome)
            if (outcome is Outcome.Ok) {
                mutable.value = Loadable.Ready(current.copy(liked = true, likes = current.likes?.plus(1)))
            }
        }
    }

    /** Shows [message] in the snackbar. */
    fun notice(message: String) = say(message)
}

/** One article with images, tags and related items. */
@Composable
fun ArticleScreen(articleId: String, onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val viewModel = appViewModel(key = "article:$articleId") { ArticleViewModel(explore, member, articleId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val account = appAccount()
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(viewModel.messages, snackbar)
    val loginText = stringResource(R.string.login_required)
    val article = (state as? Loadable.Ready)?.value
    ZeroPageFrame(
        title = stringResource(R.string.articles_title),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        actions = {
            if (article != null) {
                IconButton(onClick = { if (account == null) viewModel.notice(loginText) else viewModel.like() }) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.LikeSelected.vector(),
                        contentDescription = stringResource(R.string.article_like),
                        tint = if (article.liked) ZeroTheme.colors.accent else ZeroTheme.colors.content,
                    )
                }
            }
        },
    ) { padding ->
        LoadableContent(state, padding, onRetry = viewModel::reload) { info ->
            LazyColumn(contentPadding = listPadding(padding)) {
                item(key = "title") {
                    Text(
                        text = info.title,
                        style = ZeroTheme.typography.title,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = TextEdge, vertical = 8.dp),
                    )
                }
                info.likes?.let { likes ->
                    item(key = "likes") {
                        Text(
                            text = stringResource(R.string.novel_likes, likes),
                            style = ZeroTheme.typography.caption,
                            color = ZeroTheme.colors.contentMuted,
                            modifier = Modifier.padding(horizontal = TextEdge),
                        )
                    }
                }
                items(info.paragraphs.size, key = { "p:$it" }) { index ->
                    Text(
                        text = info.paragraphs[index],
                        style = ZeroTheme.typography.body,
                        modifier = Modifier.padding(horizontal = TextEdge, vertical = 5.dp),
                    )
                }
                items(info.images, key = { "img:$it" }) { url ->
                    RemoteImage(
                        url = url,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp)),
                    )
                }
                if (info.tags.isNotEmpty()) {
                    item(key = "tags") {
                        TagFlow(
                            tags = info.tags,
                            onClick = { onNavigate(AppRoute.Search(it)) },
                            modifier = Modifier.padding(horizontal = TextEdge, vertical = 10.dp),
                        )
                    }
                }
                if (info.relatedComics.isNotEmpty()) {
                    item(key = "comics-title") { SectionTitle(stringResource(R.string.related_comics)) }
                    item(key = "comics") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(info.relatedComics, key = { it.id }) { comic ->
                                ComicRowTile(comic, onClick = { onNavigate(AppRoute.AlbumDetail(comic.id)) })
                            }
                        }
                    }
                }
                if (info.relatedArticles.isNotEmpty()) {
                    item(key = "articles-title") { SectionTitle(stringResource(R.string.related_articles)) }
                    items(info.relatedArticles, key = { "rel:${it.id}" }) { related ->
                        ArticleRow(related, onClick = { onNavigate(AppRoute.Article(related.id)) })
                    }
                }
            }
        }
    }
}
