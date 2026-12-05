package com.crimsonlibrary.app.discovery

import java.util.Locale

/** Keeps discovery separate from the owned catalogue, wishlist and dismissed recommendations. */
object DiscoveryEligibility {
    fun filter(
        books: List<GoogleBook>,
        excludedTitles: Collection<String>,
        savedIds: Set<String>,
        dismissedIds: Set<String>
    ): List<GoogleBook> {
        val owned = excludedTitles.asSequence().map { normalise(it) }.filter(String::isNotEmpty).toSet()
        return books.distinctBy { it.id }.filter { book ->
            book.id !in savedIds &&
                book.id !in dismissedIds &&
                normalise(book.title) !in owned
        }
    }

    private fun normalise(value: String): String = value.trim().lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .replace(Regex("\\s+"), " ").trim()
}
