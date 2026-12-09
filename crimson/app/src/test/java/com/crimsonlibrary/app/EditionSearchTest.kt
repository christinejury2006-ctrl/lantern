package com.crimsonlibrary.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditionSearchTest {
    private fun book(id: String, title: String, author: String) = ShelfItem(id, title, author, "", null, "UNREAD", 0, 0, 0, 1, 0, 0, null, "", null, "EPUB", id, 10, id)

    @Test fun manualSearchCanFindDifferentTitlesAndRequiresAllTerms() {
        val original = book("a", "The Original", "A Writer")
        val translated = book("b", "Le Livre", "A Writer")
        val unrelated = book("c", "Le Livre", "Another Person")
        assertEquals(listOf("b"), EditionSearch.find("a", "livre WRITER", listOf(original, translated, unrelated, translated)).map { it.id })
        assertTrue(EditionSearch.find("a", "a", listOf(original, translated)).isEmpty())
        assertTrue(EditionSearch.find("a", "The Original", listOf(original)).isEmpty())
        assertTrue(EditionSearch.find("a", "x".repeat(161), listOf(original)).isEmpty())
    }
}
