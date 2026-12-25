package com.jmcomiccu.data

import com.jmcomiccu.comic.ComicCard
import io.kazusa.jmcomic.core.api.SearchQueryComposer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Tags and words hidden from lists and search on this device, one per line in [store]. */
class BlockedWords(private val store: TextStore) {
    private val mutable = MutableStateFlow(store.read()?.lines()?.filter { it.isNotBlank() }.orEmpty())

    val words: StateFlow<List<String>> = mutable.asStateFlow()

    /** Adds [text] without spaces or a leading `#`; returns false when nothing is left. */
    fun add(text: String): Boolean {
        val word = text.trim().removePrefix("#").filterNot { it.isWhitespace() }
        if (word.isEmpty()) return false
        if (mutable.value.none { it.equals(word, ignoreCase = true) }) save(mutable.value + word)
        return true
    }

    fun remove(word: String) = save(mutable.value - word)

    private fun save(words: List<String>) {
        mutable.value = words
        store.write(words.joinToString("\n").ifEmpty { null })
    }
}

/** Comics whose title and author contain none of [words]. */
internal fun List<ComicCard>.withoutBlocked(words: List<String>): List<ComicCard> =
    if (words.isEmpty()) {
        this
    } else {
        filterNot { comic -> words.any { comic.title.contains(it, ignoreCase = true) || comic.author.contains(it, ignoreCase = true) } }
    }

/** Search text with [words] excluded by tag; album numbers and blank queries stay unchanged. */
internal fun searchExcluding(query: String, words: List<String>): String {
    val text = query.trim()
    if (text.isEmpty() || words.isEmpty() || text.removePrefix("JM").removePrefix("jm").all { it.isDigit() }) return query
    return SearchQueryComposer.compose(text, excludeTags = words.filterNot { text.contains(it, ignoreCase = true) })
}
