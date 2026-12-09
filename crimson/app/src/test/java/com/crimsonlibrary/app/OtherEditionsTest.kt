package com.crimsonlibrary.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OtherEditionsTest {
    private fun book(id: String, title: String = "A Shared Story", author: String = "A. Writer", format: String = "EPUB", isbn: String? = null) =
        ShelfItem(id, title, author, "", null, "UNREAD", 0, 0, 0, 1, 0, 0, null, "", null, format, id, 10, id,
            isbn = isbn)

    @Test fun findsPossibleEditionsWithoutCollapsingDifferentFormatsOrIdentifiers() {
        val original = book("one", isbn = "9780140328721")
        val pdf = book("two", "A Shared Story", "A Writer", "PDF", "9780306406157")
        val mobi = book("three", format = "MOBI")
        val differentAuthor = book("four", author = "Another Writer")
        val suggestions = LibraryCatalogue.possibleOtherEditions(original, listOf(original, pdf, mobi, pdf, differentAuthor))
        assertEquals(listOf("three", "two"), suggestions.map { it.id })
        assertEquals(listOf("MOBI", "PDF"), suggestions.map { it.format })
    }

    @Test fun missingAndPlaceholderMetadataNeverGeneratesGroups() {
        listOf(book("a", title = "Untitled"), book("b", title = ""), book("c", author = "Unknown author"),
            book("d", author = " ")).forEach { original ->
            assertTrue(LibraryCatalogue.possibleOtherEditions(original, listOf(original.copy(id = "other"))).isEmpty())
        }
    }
}
