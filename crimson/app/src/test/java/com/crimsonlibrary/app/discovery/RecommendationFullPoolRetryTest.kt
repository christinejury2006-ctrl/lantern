package com.crimsonlibrary.app.discovery

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RecommendationFullPoolRetryTest {
    private fun book(id: String) = GoogleBook(id = id, title = "Book $id", authors = listOf("Author $id"),
        description = null, categories = emptyList(), publishedDate = null, language = null,
        thumbnailUrl = null, previewUrl = null, infoUrl = null, pageCount = null, isEbook = false)

    @Test fun retryFetchesFailedWaveEvenWhenPartialResultsFilledTheShelf() = runBlocking {
        val partial = loadRecommendationPages(-1, false, emptyList(), 1, maxPages = 1,
            fetchPage = { QueryWaveResult(listOf(book("partial")), false) }, rank = { it })
        assertTrue(partial.incomplete)
        var requested = -1
        val retry = loadRecommendationPages(partial.lastSuccessfulGeneration, false, partial.books, 1, maxPages = 1,
            fetchPage = { requested = it.generation; QueryWaveResult(listOf(book("recovered")), true) }, rank = { it })
        assertEquals(0, requested)
        assertFalse(retry.incomplete)
        assertEquals(0, retry.lastSuccessfulGeneration)
        assertEquals(listOf("partial", "recovered"), retry.books.map { it.id })
    }
}
