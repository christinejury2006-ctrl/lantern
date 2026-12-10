package com.crimsonlibrary.app.discovery

import com.crimsonlibrary.app.CatalogueRules
import java.util.Calendar
import java.util.Locale
import kotlin.math.ln

/** Minimal catalogue identity used to keep recommendations out of every library state. */
data class LibraryWorkIdentity(
    val title: String,
    val author: String,
    val isbn: String? = null
)

/**
 * Recommendation ranking adapted from Lore's active Reading Nook pipeline.
 *
 * It keeps genre relevance, popularity, recency and discovery as separate lanes, then fills one
 * shelf without allowing a single author or edition to dominate it.
 */
object RecommendationEngine {
    private const val SHELF_SIZE = 12

    fun filterAndRank(
        candidates: List<GoogleBook>,
        subjects: List<String>,
        library: Collection<LibraryWorkIdentity>,
        excludedTitles: Collection<String>,
        savedIds: Set<String>,
        dismissedIds: Set<String>,
        avoidIds: Set<String> = emptySet(),
        limit: Int = SHELF_SIZE,
        savedWorks: Collection<GoogleBook> = emptyList(),
        dismissedWorks: Collection<GoogleBook> = emptyList(),
        ownedWorks: Collection<GoogleBook> = emptyList()
    ): List<GoogleBook> {
        // Full title/author/ISBN identities are more precise. Keep title-only exclusion as a
        // startup fallback until Room has emitted its catalogue rows.
        val ownedTitles = if (library.isEmpty()) excludedTitles.map(::normalise).filter(String::isNotEmpty).toSet() else emptySet()
        val unique = mutableListOf<GoogleBook>()
        candidates.forEach { candidate ->
            if (candidate.id.isBlank() || candidate.title.isBlank()) return@forEach
            if (candidate.id in savedIds || candidate.id in dismissedIds) return@forEach
            if (savedWorks.any { sameWork(candidate, it) } || dismissedWorks.any { sameWork(candidate, it) } || ownedWorks.any { sameWork(candidate, it) }) return@forEach
            if (normalise(candidate.title) in ownedTitles) return@forEach
            if (library.any { sameWork(candidate, it) }) return@forEach
            if (unique.any { sameWork(candidate, it) }) return@forEach
            unique += candidate
        }
        return rank(unique, subjects, avoidIds, limit)
    }

    fun rank(
        candidates: List<GoogleBook>,
        subjects: List<String>,
        avoidIds: Set<String> = emptySet(),
        limit: Int = SHELF_SIZE
    ): List<GoogleBook> {
        if (candidates.isEmpty() || limit <= 0) return emptyList()
        val phrases = subjects.map(::normalise).filter(String::isNotBlank).distinct()
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)

        data class Scored(
            val book: GoogleBook,
            val genre: Int,
            val quality: Double,
            val popularity: Double,
            val year: Int
        )

        val scored = candidates.map { book ->
            val year = book.publishedDate?.take(4)?.toIntOrNull() ?: 0
            val popularity = book.averageRating.coerceIn(0f, 5f) *
                ln(1.0 + book.ratingsCount.coerceAtLeast(0))
            val ageScore = when {
                year >= currentYear - 1 -> 2.2
                year >= currentYear - 3 -> 1.2
                year >= currentYear - 8 -> 0.4
                else -> 0.0
            }
            Scored(book, genreStrength(book, phrases), popularity * 0.45 + ageScore, popularity, year)
        }

        val genreOrder = compareByDescending<Scored> { it.genre }
            .thenByDescending { it.quality }
            .thenBy { it.book.id }
        val relevant = if (phrases.isEmpty()) scored else scored.filter { it.genre > 0 }
        val fallback = scored.sortedWith(genreOrder)
        val core = relevant.filter { it.genre >= 2 }.sortedWith(genreOrder)
        val popular = relevant.filter {
            it.genre >= 1 && ((it.book.ratingsCount >= 80 && it.book.averageRating >= 3.7f) || it.popularity >= 8.0)
        }.sortedWith(compareByDescending<Scored> { it.popularity }.thenByDescending { it.genre }.thenBy { it.book.id })
        val recent = relevant.filter { it.year >= currentYear - 3 }
            .sortedWith(compareByDescending<Scored> { it.year }.thenByDescending { it.genre }.thenByDescending { it.quality })
        val popularIds = popular.take(8).map { it.book.id }.toSet()
        val recentIds = recent.take(8).map { it.book.id }.toSet()
        val discovery = relevant.filter { it.book.id !in popularIds && it.book.id !in recentIds }
            .sortedWith(compareByDescending<Scored> { it.genre }.thenByDescending { it.quality }.thenBy { it.book.id })

        val picked = mutableListOf<GoogleBook>()
        val usedIds = mutableSetOf<String>()
        val authorCounts = mutableMapOf<String, Int>()

        fun add(row: Scored, skipAvoided: Boolean): Boolean {
            val book = row.book
            if (picked.size >= limit || book.id in usedIds) return false
            if (skipAvoided && book.id in avoidIds) return false
            if (picked.any { sameWork(it, book) }) return false
            val author = authorKey(book.authors.firstOrNull().orEmpty())
            if (author.isNotEmpty() && (authorCounts[author] ?: 0) >= 2) return false
            picked += book
            usedIds += book.id
            if (author.isNotEmpty()) authorCounts[author] = (authorCounts[author] ?: 0) + 1
            return true
        }

        fun take(rows: List<Scored>, quota: Int) {
            var count = 0
            rows.forEach { row ->
                if (count >= quota || picked.size >= limit) return@forEach
                if (add(row, skipAvoided = true)) count++
            }
        }

        // Lore's 4/3/3/2 mix: relevant core picks, popular titles, recent releases, and discovery.
        take(core, 4)
        take(popular, 3)
        take(recent, 3)
        take(discovery, 2)
        fallback.forEach { if (picked.size < limit) add(it, skipAvoided = true) }
        // A refresh should prefer new work, but an exhausted candidate pool must still fill slots.
        fallback.forEach { if (picked.size < limit) add(it, skipAvoided = false) }
        return picked
    }

    fun sameWork(a: GoogleBook, b: GoogleBook): Boolean {
        if (a.id == b.id) return true
        val leftIsbn = normaliseIsbn(a.isbn)
        val rightIsbn = normaliseIsbn(b.isbn)
        if (leftIsbn != null && leftIsbn == rightIsbn) return true
        return normalise(a.title) == normalise(b.title) &&
            authorsCompatible(a.authors, b.authors)
    }

    fun sameWork(book: GoogleBook, library: LibraryWorkIdentity): Boolean {
        val bookIsbn = normaliseIsbn(book.isbn)
        val libraryIsbn = normaliseIsbn(library.isbn)
        if (bookIsbn != null && libraryIsbn != null && bookIsbn == libraryIsbn) return true
        return normalise(book.title) == normalise(library.title) &&
            authorsCompatible(book.authors, listOf(library.author))
    }

    private fun genreStrength(book: GoogleBook, phrases: List<String>): Int {
        if (phrases.isEmpty()) return 1
        val categories = normalise(book.categories.joinToString(" "))
        val title = normalise(book.title)
        val description = normalise(book.description.orEmpty().take(1200))
        var best = 0
        phrases.forEach { phrase ->
            val score = when {
                containsPhrase(categories, phrase) -> 3
                containsPhrase(title, phrase) -> 2
                containsPhrase(description, phrase) -> 1
                else -> 0
            }
            if (score > best) best = score
        }
        return best
    }

    private fun containsPhrase(haystack: String, phrase: String): Boolean =
        phrase.isNotBlank() && " $haystack ".contains(" $phrase ")

    private fun authorsCompatible(left: List<String>, right: List<String>): Boolean {
        // Import fallback values are not an author identity. Treating two unknown
        // authors as the same person can hide unrelated books from discovery.
        val a = left.map(::normalise).filter { it.isNotBlank() && it != "unknown author" }
        val b = right.map(::normalise).filter { it.isNotBlank() && it != "unknown author" }
        return a.any { first -> b.any { second -> authorCompatible(first, second) } }
    }

    private fun authorCompatible(a: String, b: String): Boolean {
        if (a == b) return true
        val left = a.split(" ").filter(String::isNotBlank)
        val right = b.split(" ").filter(String::isNotBlank)
        if (left.size < 2 || right.size < 2) return false
        if (left.last() != right.last() || left.last().length < 4) return false
        return left.first() == right.first() ||
            ((left.first().length == 1 || right.first().length == 1) && left.first().first() == right.first().first())
    }

    private fun authorKey(value: String): String {
        val parts = normalise(value).split(" ").filter(String::isNotBlank)
        return if (parts.size >= 2) parts.first() + " " + parts.last() else parts.joinToString(" ")
    }

    private fun normaliseIsbn(value: String?): String? {
        val isbn = value?.let(CatalogueRules::normaliseIsbn) ?: return null
        if (isbn.length == 13) return isbn
        val prefix = "978" + isbn.take(9)
        val sum = prefix.mapIndexed { index, c -> c.digitToInt() * if (index % 2 == 0) 1 else 3 }.sum()
        return prefix + ((10 - sum % 10) % 10)
    }

    private fun normalise(value: String): String = value.lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .replace(Regex("\\s+"), " ").trim()
}
