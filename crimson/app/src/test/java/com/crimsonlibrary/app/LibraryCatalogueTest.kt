package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test

class LibraryCatalogueTest {
    private fun book(
        id: String,
        title: String,
        author: String,
        format: String = "EPUB",
        description: String = "",
        status: String = "UNREAD",
        progress: Int = 0,
        importedAt: Long = 1,
        lastOpened: Long = 0,
        series: String = "",
        seriesNumber: Int? = null,
        isbn: String? = null,
        asin: String? = null,
        publisher: String? = null,
        language: String? = null
    ) = ShelfItem(
        id = id, title = title, author = author, description = description,
        coverPath = null, status = status, position = 0, lastOpened = lastOpened,
        positionRevision = 0, importedAt = importedAt, progressPercent = progress,
        epubScrollOffset = 0, epubLocator = null, series = series, seriesNumber = seriesNumber,
        format = format, relativePath = "$id.$format", bytes = 100, sha256 = id,
        isbn = isbn, asin = asin, publisher = publisher, language = language
    )

    @Test fun multiTermSearchIncludesDescriptionAndFormatButRequiresEveryTerm() {
        val target = book("a", "The Glass Garden", "A. Writer", description = "botanical mystery")
        val other = book("b", "Glass House", "B. Writer")
        assertEquals(listOf("a"), LibraryCatalogue.filterAndSort(listOf(target, other), "glass botanical").map { it.id })
        assertEquals(listOf("a"), LibraryCatalogue.filterAndSort(listOf(target, other), "garden EPUB").map { it.id })
        assertTrue(LibraryCatalogue.filterAndSort(listOf(target, other), "glass missing").isEmpty())
    }

    @Test fun filtersByFormatAndReadingState() {
        val unread = book("a", "Unread", "A", format = "MOBI")
        val reading = book("b", "Reading", "B", format = "AZW3", status = "READING", progress = 42)
        val finished = book("c", "Finished", "C", format = "PDF", status = "READING", progress = 100)
        val books = listOf(unread, reading, finished)
        assertEquals(listOf("a"), LibraryCatalogue.filterAndSort(books, format = "MOBI").map { it.id })
        assertEquals(listOf("b"), LibraryCatalogue.filterAndSort(books, readingState = "Reading").map { it.id })
        assertEquals(listOf("a"), LibraryCatalogue.filterAndSort(books, readingState = "Unread").map { it.id })
        assertEquals(listOf("c"), LibraryCatalogue.filterAndSort(books, readingState = "Finished").map { it.id })
    }

    @Test fun collectionFilterAndSortAreDeterministic() {
        val first = book("a", "Zebra", "Writer B", importedAt = 20, lastOpened = 5, progress = 30)
        val second = book("b", "Apple", "Writer A", importedAt = 10, lastOpened = 30, progress = 80)
        val memberships = listOf(CollectionBook("favourites", "a"), CollectionBook("favourites", "b"))
        assertEquals(listOf("b", "a"), LibraryCatalogue.filterAndSort(listOf(first, second), collectionId = "favourites", memberships = memberships, sorting = "Title").map { it.id })
        assertEquals(listOf("b", "a"), LibraryCatalogue.filterAndSort(listOf(first, second), sorting = "Last opened").map { it.id })
        assertEquals(listOf("b", "a"), LibraryCatalogue.filterAndSort(listOf(first, second), sorting = "Progress").map { it.id })
        assertTrue(LibraryCatalogue.filterAndSort(listOf(first, second), collectionId = "missing", memberships = memberships).isEmpty())
    }

    @Test fun possibleDuplicatesAreAdvisoryAndNormalisePunctuationAndCase() {
        val editionOne = book("a", "The Glass-Garden!", "A. WRITER")
        val editionTwo = book("b", "the glass garden", "a writer")
        val distinctAuthor = book("c", "The Glass Garden", "Different Author")
        val groups = LibraryCatalogue.possibleDuplicateGroups(listOf(editionOne, editionTwo, distinctAuthor))
        assertEquals(1, groups.size)
        assertEquals(setOf("a", "b"), groups.single().map { it.id }.toSet())
        assertEquals(2, LibraryCatalogue.possibleDuplicateGroups(listOf(editionOne, editionTwo, distinctAuthor)).flatten().size)
    }
    @Test fun seriesSortKeepsUnassignedBooksAfterOrderedVolumes() {
        val unassigned = book("a", "Standalone", "Writer", series = "")
        val volumeTwo = book("b", "Second", "Writer", series = "Moon Cycle", seriesNumber = 2)
        val volumeOne = book("c", "First", "Writer", series = "Moon Cycle", seriesNumber = 1)
        assertEquals(listOf("c", "b", "a"), LibraryCatalogue.filterAndSort(
            listOf(unassigned, volumeTwo, volumeOne), sorting = "Series"
        ).map { it.id })
    }


    @Test fun duplicateReviewUsesEditionIdentifiersAndDoesNotCollapseKnownDifferentEditions() {
        val sameIsbnA = book("a", "A Different Title", "Writer", isbn = "978-0-306-40615-7")
        val sameIsbnB = book("b", "A Different Title, Revised", "Another Name", isbn = "9780306406157")
        val differentIsbn = book("c", "The Glass Garden", "A. Writer", isbn = "9780140328721")
        val unidentifiedA = book("d", "The Glass Garden", "A. Writer")
        val unidentifiedB = book("e", "the glass-garden", "a writer")
        val groups = LibraryCatalogue.possibleDuplicateGroups(
            listOf(sameIsbnA, sameIsbnB, differentIsbn, unidentifiedA, unidentifiedB)
        )
        assertTrue(groups.any { it.map(ShelfItem::id).toSet() == setOf("a", "b") })
        assertTrue(groups.any { it.map(ShelfItem::id).toSet() == setOf("d", "e") })
        assertFalse(groups.any { group -> "c" in group.map(ShelfItem::id) && "d" in group.map(ShelfItem::id) })
        val identifierGroup = groups.single { group -> group.any { it.id == "a" } }
        assertEquals("matching ISBN", LibraryCatalogue.duplicateEvidenceLabel(identifierGroup))
        val fallbackGroup = groups.single { group -> group.any { it.id == "d" } }
        assertEquals("title and author match; verify edition", LibraryCatalogue.duplicateEvidenceLabel(fallbackGroup))
    }

    @Test fun incompleteMetadataDoesNotCreateFalseDuplicateGroups() {
        val entries = listOf(
            book("a", "Same Title", "Unknown author"),
            book("b", "Same Title", "UNKNOWN AUTHOR"),
            book("c", "Untitled", "Writer"),
            book("d", "Untitled", "Writer"),
            book("e", "---", "Writer"),
            book("f", "---", "Writer"),
            book("g", "A Known Title", "Writer"),
            book("h", "A Known Title", "Writer"),
            book("i", "Missing", ""),
            book("j", "Missing", "")
        )
        val groups = LibraryCatalogue.possibleDuplicateGroups(entries)
        assertEquals(1, groups.size)
        assertEquals(setOf("g", "h"), groups.single().map { it.id }.toSet())
        assertEquals(10, entries.size) // review never removes or merges books
    }

    @Test fun matchingIdentifierStillGroupsBooksWithMissingMetadata() {
        val isbn = "9780306406157"
        val books = listOf(book("a", "Untitled", "Unknown author", isbn = isbn),
            book("b", "Untitled", "Unknown author", isbn = isbn))
        val group = LibraryCatalogue.possibleDuplicateGroups(books).single()
        assertEquals(setOf("a", "b"), group.map { it.id }.toSet())
        assertEquals("matching ISBN", LibraryCatalogue.duplicateEvidenceLabel(group))
    }

    @Test fun metadataFieldsAreSearchableAndPublisherLanguageSortsAreDeterministic() {
        val alpha = book("a", "Garden", "Writer", publisher = "Zeta Press", language = "en", isbn = "9780306406157")
        val beta = book("b", "Ocean", "Writer", publisher = "Alpha House", language = "fr", asin = "B012345678")
        val books = listOf(alpha, beta)
        assertEquals(listOf("a"), LibraryCatalogue.filterAndSort(books, "9780306406157").map { it.id })
        assertEquals(listOf("b"), LibraryCatalogue.filterAndSort(books, "alpha").map { it.id })
        assertEquals(listOf("b", "a"), LibraryCatalogue.filterAndSort(books, sorting = "Publisher").map { it.id })
        assertEquals(listOf("a", "b"), LibraryCatalogue.filterAndSort(books, sorting = "Language").map { it.id })
    }
}
