package com.jmcomiccu.comic

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** State of a paged comic list. */
@Immutable
data class PagedState(
    val items: List<ComicCard> = emptyList(),
    val nextPage: Int = 1,
    val total: Int? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: String? = null,
    val endReached: Boolean = false,
) {
    /** True before the first page arrives. */
    val initial: Boolean get() = items.isEmpty() && !endReached
}

/** Loads pages from [fetch] one after another and merges them by comic id. */
class ComicPager(
    private val scope: CoroutineScope,
    private val fetch: suspend (page: Int) -> Outcome<ComicPage>,
) {
    private val mutable = MutableStateFlow(PagedState())
    private var job: Job? = null

    val state: StateFlow<PagedState> = mutable.asStateFlow()

    /** Loads the first page again; [clear] empties the list right away. */
    fun refresh(pull: Boolean = false, clear: Boolean = false) {
        job?.cancel()
        mutable.value = if (clear) {
            PagedState(loading = true)
        } else {
            mutable.value.copy(loading = true, refreshing = pull, error = null)
        }
        job = scope.launch { load(page = 1, replace = true) }
    }

    /** Loads the next page unless one is loading, failed or none is left. */
    fun loadMore() {
        val current = mutable.value
        if (current.loading || current.endReached || current.error != null) return
        mutable.value = current.copy(loading = true)
        job = scope.launch { load(page = current.nextPage, replace = false) }
    }

    /** Clears the last error and loads the next page. */
    fun retry() {
        mutable.value = mutable.value.copy(error = null)
        if (mutable.value.items.isEmpty()) refresh() else loadMore()
    }

    private suspend fun load(page: Int, replace: Boolean) {
        val before = mutable.value
        mutable.value = when (val outcome = fetch(page)) {
            is Outcome.Err -> before.copy(loading = false, refreshing = false, error = outcome.message)
            is Outcome.Ok -> {
                val base = if (replace) emptyList() else before.items
                val merged = (base + outcome.value.comics).distinctBy { it.id }
                val total = outcome.value.total ?: before.total
                PagedState(
                    items = merged,
                    nextPage = page + 1,
                    total = total,
                    endReached = outcome.value.comics.isEmpty() ||
                        merged.size == base.size ||
                        (total != null && merged.size >= total),
                )
            }
        }
    }
}
