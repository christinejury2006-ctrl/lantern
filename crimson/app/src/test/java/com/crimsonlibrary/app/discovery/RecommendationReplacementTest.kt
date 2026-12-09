package com.crimsonlibrary.app.discovery

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RecommendationReplacementTest {
    private fun book(id: String) = GoogleBook(id, "Title $id", listOf("Author"), null, emptyList(), null, null, null, null, null, null, false)

    @Test fun replacementRetainsPersonalizedSeedAndStillFetchesGenrePage() = runBlocking {
        var calls = 0
        val result = loadRecommendationPages(-1, true, listOf(book("personal")), 1, maxPages = 1,
            fetchPage = { calls++; QueryWaveResult(listOf(book("genre")), true) }, rank = { it })
        assertEquals(1, calls)
        assertEquals(listOf("personal", "genre"), result.books.map { it.id })
        assertFalse(result.incomplete)
    }

    @Test fun failedReplacementIsMarkedIncompleteAndDoesNotAdvanceGeneration() = runBlocking {
        val result = loadRecommendationPages(5, true, emptyList(), 4, maxPages = 1,
            fetchPage = { throw java.io.IOException("offline") }, rank = { it })
        assertTrue(result.incomplete)
        assertEquals(-1, result.lastSuccessfulGeneration)
    }
}
