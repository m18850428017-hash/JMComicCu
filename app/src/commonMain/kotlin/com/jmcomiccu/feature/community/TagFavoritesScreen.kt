package com.jmcomiccu.feature.community

import com.jmcomiccu.feature.comic.TagCardSkeleton
import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.AccountSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.jmcomiccu.feature.account.SignInFeature
import com.jmcomiccu.feature.account.SignInPage
import com.jmcomiccu.feature.account.appAccount
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.TagFlow
import com.jmcomiccu.feature.comic.errorText
import com.jmcomiccu.feature.shelf.NameDialog
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.ConfirmDialog
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.ZeroPage
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add

/** Favorite tags of the account. */
@Immutable
data class TagFavoritesState(
    val tags: List<String> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

/** Loads and edits the favorite tags. */
class TagFavoritesViewModel(private val source: AccountSource) : ViewModel() {
    private val mutable = MutableStateFlow(TagFavoritesState())
    private val mutableResults = MutableSharedFlow<Outcome<Unit>>(extraBufferCapacity = 4)

    val state: StateFlow<TagFavoritesState> = mutable.asStateFlow()

    /** Results of adding and removing. */
    val results: SharedFlow<Outcome<Unit>> = mutableResults.asSharedFlow()

    init {
        refresh()
    }

    fun refresh() {
        mutable.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            mutable.value = when (val outcome = source.tagFavorites()) {
                is Outcome.Ok -> TagFavoritesState(tags = outcome.value, loading = false)
                is Outcome.Err -> mutable.value.copy(loading = false, error = outcome.message)
            }
        }
    }

    fun add(tag: String) = update(listOf(tag), add = true)

    fun remove(tag: String) = update(listOf(tag), add = false)

    private fun update(tags: List<String>, add: Boolean) {
        viewModelScope.launch {
            val outcome = source.updateTagFavorites(tags, add)
            mutableResults.emit(outcome)
            if (outcome is Outcome.Ok) refresh()
        }
    }
}

/** Favorite tags: tap to search, long press to remove. */
@Composable
fun TagFavoritesScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val account = appAccount()
    if (account == null) {
        ZeroPageFrame(title = stringResource(R.string.tags_title), onBack = onBack) { padding ->
            SignInPage(padding, SignInFeature.TagFavorites)
        }
        return
    }
    var adding by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<String?>(null) }
    val viewModel = account?.let { appViewModel(key = "tags:${it.id}") { TagFavoritesViewModel(accountSource) } }
    val state = viewModel?.state?.collectAsStateWithLifecycle()?.value

    ZeroPage(
        title = stringResource(R.string.tags_title),
        onBack = onBack,
        actions = {
            if (viewModel != null) {
                IconButton(onClick = { adding = true }) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Add.vector(),
                        contentDescription = stringResource(R.string.tags_add),
                        tint = ZeroTheme.colors.content,
                    )
                }
            }
        },
    ) {
        when {
            viewModel == null || state == null -> Unit
            state.loading && state.tags.isEmpty() -> item(key = "loading") {
                TagCardSkeleton()
            }
            state.error != null && state.tags.isEmpty() -> item(key = "error") {
                StateMessage(errorText(state.error), onRetry = viewModel::refresh)
            }
            state.tags.isEmpty() -> item(key = "empty") {
                StateMessage(
                    message = stringResource(R.string.tags_empty),
                    hint = stringResource(R.string.tags_empty_hint),
                    actionText = stringResource(R.string.tags_add),
                    onAction = { adding = true },
                )
            }
            else -> {
                item(key = "tags") {
                    Card(
                        modifier = Modifier.animateItem().fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        contentPadding = PaddingValues(16.dp),
                    ) {
                        TagFlow(
                            tags = state.tags,
                            onClick = { onNavigate(AppRoute.Search(it)) },
                            onLongClick = { removing = it },
                        )
                        Text(
                            text = stringResource(R.string.tags_hint),
                            style = ZeroTheme.typography.caption,
                            color = ZeroTheme.colors.contentMuted,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(24.dp)) }
    }

    if (viewModel != null) {
        val doneText = stringResource(R.string.folders_done)
        val failedText = stringResource(R.string.action_failed)
        val context = LocalContext.current
        LaunchedEffect(viewModel) {
            viewModel.results.collect { outcome ->
                val message = when (outcome) {
                    is Outcome.Ok -> doneText
                    is Outcome.Err -> outcome.message.ifBlank { failedText }
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
    if (adding && viewModel != null) {
        NameDialog(
            title = stringResource(R.string.tags_add),
            initial = "",
            label = stringResource(R.string.tags_name),
            invalid = stringResource(R.string.tags_invalid),
            onDismiss = { adding = false },
            onConfirm = { name ->
                val clean = name.trim()
                if (clean.isEmpty() || clean in state?.tags.orEmpty() || state?.tags.orEmpty().size >= MaxTags) {
                    false
                } else {
                    viewModel.add(clean)
                    true
                }
            },
        )
    }
    removing?.let { tag ->
        ConfirmDialog(
            title = stringResource(R.string.tags_remove),
            message = tag,
            onDismiss = { removing = null },
            onConfirm = {
                removing = null
                viewModel?.remove(tag)
            },
        )
    }
}

/** Largest number of favorite tags. */
private const val MaxTags = 50
