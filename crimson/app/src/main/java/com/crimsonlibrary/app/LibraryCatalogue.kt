package com.crimsonlibrary.app

import java.util.Locale

/**
 * Deterministic catalogue query pipeline shared by the shelf UI and JVM tests.
 * Filtering is deliberately non-destructive: it never changes library state or files.
 */
object LibraryCatalogue {
    const val ALL = "All"

    fun filterAndSort(
        books: List<ShelfItem>,
        query: String = "",
        format: String = ALL,
        readingState: String = ALL,
        collectionId: String = "",
        memberships: List<CollectionBook> = emptyList(),
        sorting: String = "Recent",
        collections: List<LibraryCollection> = emptyList()
    ): List<ShelfItem> {
        val terms = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter(String::isNotBlank)
        val memberIds = if (collectionId.isBlank()) null else memberships.asSequence()
            .filter { it.collectionId == collectionId }.map { it.bookId }.toSet()

        val collectionNames = collections.associate { it.id to it.name }
        val namesByBook = memberships.groupBy { it.bookId }.mapValues { (_, entries) -> entries.mapNotNull { collectionNames[it.collectionId] } }
        val filtered = books.filter { book ->
            val haystack = (listOf(book.title, book.author, book.description, book.series, book.format, book.isbn.orEmpty(), book.asin.orEmpty(), book.publisher.orEmpty(), book.publicationDate.orEmpty(), book.language.orEmpty(),
                if (book.format == "AUDIO_BUNDLE" || book.format == "AUDIO") "audiobook tracks" else "",
                if (book.format == ComicArchive.CBZ || book.format == ComicArchive.CBR) "comic comics" else "") + namesByBook[book.id].orEmpty())
                .joinToString(" ").lowercase(Locale.ROOT)
            val matchesQuery = terms.all { it in haystack }
            val matchesFormat = format == ALL || book.format.equals(format, ignoreCase = true) ||
                (format == "Comics" && book.format in setOf(ComicArchive.CBZ, ComicArchive.CBR)) ||
                (format == "AUDIO" && book.format == "AUDIO_BUNDLE")
            val matchesState = when (readingState) {
                "Unread" -> book.progressPercent <= 0 && book.status != "READING"
                "Reading" -> book.status == "READING" && book.progressPercent < 100
                "Finished" -> book.progressPercent >= 100
                else -> true
            }
            matchesQuery && matchesFormat && matchesState && (memberIds == null || book.id in memberIds)
        }

        return when (sorting) {
            "Title" -> filtered.sortedWith(compareBy<ShelfItem> { it.title.trim().lowercase(Locale.ROOT) }.thenBy { it.author.lowercase(Locale.ROOT) })
            "Author" -> filtered.sortedWith(compareBy<ShelfItem> { it.author.trim().lowercase(Locale.ROOT) }.thenBy { it.title.lowercase(Locale.ROOT) })
            "Publisher" -> filtered.sortedWith(compareBy<ShelfItem> { it.publisher.orEmpty().trim().lowercase(Locale.ROOT).ifBlank { "\uffff" } }.thenBy { it.title.lowercase(Locale.ROOT) })
            "Language" -> filtered.sortedWith(compareBy<ShelfItem> { it.language.orEmpty().trim().lowercase(Locale.ROOT).ifBlank { "\uffff" } }.thenBy { it.title.lowercase(Locale.ROOT) })
            "Series" -> filtered.sortedWith(compareBy<ShelfItem> { it.series.isBlank() }
                .thenBy { it.series.lowercase(Locale.ROOT) }
                .thenBy { it.seriesNumber ?: Int.MAX_VALUE }.thenBy { it.title.lowercase(Locale.ROOT) })
            "Last opened" -> filtered.sortedWith(compareByDescending<ShelfItem> { it.lastOpened }.thenBy { it.title.lowercase(Locale.ROOT) })
            "Progress" -> filtered.sortedWith(compareByDescending<ShelfItem> { it.progressPercent }.thenBy { it.title.lowercase(Locale.ROOT) })
            else -> filtered.sortedWith(compareByDescending<ShelfItem> { it.importedAt }.thenBy { it.title.lowercase(Locale.ROOT) })
        }
    }

    /**
     * Candidate duplicates are advisory only. Valid ISBN/ASIN matches take precedence;
     * title/author fallback is used only when neither record has an edition identifier.
     * Two different known identifiers are never collapsed just because title and author match.
     */
    fun possibleDuplicateGroups(books: List<ShelfItem>): List<List<ShelfItem>> {
        val identified = books.mapNotNull { book ->
            val isbn = book.isbn?.let(CatalogueRules::normaliseIsbn)
            val asin = book.asin?.let(CatalogueRules::normaliseAsin)
            val key = when {
                isbn != null -> "isbn:$isbn"
                asin != null -> "asin:$asin"
                else -> null
            }
            key?.let { it to book }
        }.groupBy({ it.first }, { it.second }).values.filter { it.size > 1 }

        val unidentified = books.filter { book ->
            book.isbn?.let(CatalogueRules::normaliseIsbn) == null &&
                book.asin?.let(CatalogueRules::normaliseAsin) == null
        }
        val titleAuthorCandidates = unidentified.mapNotNull { book ->
            val title = normaliseIdentity(book.title)
            val author = normaliseIdentity(book.author)
            // Missing metadata is not evidence of a shared work: importers use these
            // placeholders when extraction fails. Never group books just because both
            // happened to receive the same placeholder.
            if (title.isBlank() || title == "untitled" || author.isBlank() || author == "unknown author") null
            else (title to author) to book
        }.groupBy({ it.first }, { it.second }).values.filter { it.size > 1 }

        return (identified + titleAuthorCandidates)
            .map { group -> group.sortedBy { it.importedAt } }
            .sortedBy { group -> group.first().title.lowercase(Locale.ROOT) }
    }

    /** Advisory only: identical non-placeholder title and author can indicate other editions.
     * Never merges records or uses edition identifiers as a work identity. */
    fun possibleOtherEditions(book: ShelfItem, candidates: List<ShelfItem>): List<ShelfItem> {
        val title = normaliseIdentity(book.title)
        val author = normaliseIdentity(book.author)
        if (title.isBlank() || title == "untitled" || author.isBlank() || author == "unknown author") return emptyList()
        return candidates.asSequence().filter { it.id != book.id && normaliseIdentity(it.title) == title &&
            normaliseIdentity(it.author) == author }.distinctBy { it.id }
            .sortedWith(compareBy<ShelfItem> { it.format.lowercase(Locale.ROOT) }.thenBy { it.importedAt }.thenBy { it.id })
            .toList()
    }

    fun duplicateEvidenceLabel(group: List<ShelfItem>): String {
        val isbns = group.mapNotNull { it.isbn?.let(CatalogueRules::normaliseIsbn) }.toSet()
        if (isbns.size == 1 && group.all { it.isbn?.let(CatalogueRules::normaliseIsbn) == isbns.first() }) {
            return "matching ISBN"
        }
        val asins = group.mapNotNull { it.asin?.let(CatalogueRules::normaliseAsin) }.toSet()
        if (asins.size == 1 && group.all { it.asin?.let(CatalogueRules::normaliseAsin) == asins.first() }) {
            return "matching ASIN"
        }
        return "title and author match; verify edition"
    }

    private fun normaliseIdentity(value: String): String = value.trim().lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().replace(Regex("\\s+"), " ")
}
