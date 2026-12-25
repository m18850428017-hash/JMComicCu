package com.jmcomiccu.comic

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** State of a paged list of any item type. */
@Immutable
data class ListState<T>(
    val items: List<T> = emptyList(),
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

/** Loads pages from [fetch] one after another and merges them by [key]. */
class ListPager<T>(
    private val scope: CoroutineScope,
    private val key: (T) -> String,
    private val fetch: suspend (page: Int) -> Outcome<Paged<T>>,
) {
    private val mutable = MutableStateFlow(ListState<T>())
    private var job: Job? = null

    val state: StateFlow<ListState<T>> = mutable.asStateFlow()

    /** Loads the first page again; [clear] empties the list right away. */
    fun refresh(pull: Boolean = false, clear: Boolean = false) {
        job?.cancel()
        mutable.value = if (clear) ListState(loading = true) else mutable.value.copy(loading = true, refreshing = pull, error = null)
        job = scope.launch { load(page = 1, replace = true) }
    }

    /** Loads the next page unless one is loading, failed or none is left. */
    fun loadMore() {
        val current = mutable.value
        if (current.loading || current.endReached || current.error != null) return
        mutable.value = current.copy(loading = true)
        job = scope.launch { load(page = current.nextPage, replace = false) }
    }

    /** Clears the last error and loads again. */
    fun retry() {
        mutable.value = mutable.value.copy(error = null)
        if (mutable.value.items.isEmpty()) refresh() else loadMore()
    }

    /** Removes items matching [predicate] from the loaded list. */
    fun remove(predicate: (T) -> Boolean) {
        mutable.value = mutable.value.copy(items = mutable.value.items.filterNot(predicate))
    }

    private suspend fun load(page: Int, replace: Boolean) {
        val before = mutable.value
        mutable.value = when (val outcome = fetch(page)) {
            is Outcome.Err -> before.copy(loading = false, refreshing = false, error = outcome.message)
            is Outcome.Ok -> {
                val base = if (replace) emptyList() else before.items
                val merged = (base + outcome.value.items).distinctBy(key)
                val total = outcome.value.total ?: before.total
                ListState(
                    items = merged,
                    nextPage = page + 1,
                    total = total,
                    endReached = outcome.value.items.isEmpty() || merged.size == base.size || (total != null && merged.size >= total),
                )
            }
        }
    }
}
