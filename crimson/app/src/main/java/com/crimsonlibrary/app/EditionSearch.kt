package com.crimsonlibrary.app

import java.util.Locale

/** Explicit search is not a work match: results require user confirmation before linking. */
internal object EditionSearch {
    fun find(anchorId: String, query: String, books: List<ShelfItem>): List<ShelfItem> {
        val clean = query.trim().lowercase(Locale.ROOT)
        if (clean.length < 2 || clean.length > 160) return emptyList()
        val terms = clean.split(Regex("\\s+")).filter(String::isNotEmpty)
        return books.asSequence().filter { it.id != anchorId }.distinctBy { it.id }.filter { book ->
            val fields = listOf(book.title, book.author, book.isbn.orEmpty(), book.asin.orEmpty(), book.series)
                .joinToString(" ").lowercase(Locale.ROOT)
            terms.all { it in fields }
        }.sortedWith(compareBy<ShelfItem> { it.title.lowercase(Locale.ROOT) }.thenBy { it.author.lowercase(Locale.ROOT) }.thenBy { it.id }).take(100).toList()
    }
}
