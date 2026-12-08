package com.crimsonlibrary.app.discovery

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RecommendationPageLoaderTest {
    private fun book(id: String) = GoogleBook(
        id = id, title = "Book $id", authors = listOf("Author $id"), description = null,
        categories = emptyList(), publishedDate = null, language = "en", thumbnailUrl = null,
        previewUrl = null, infoUrl = null, pageCount = null, isEbook = false
    )

    @Test fun skipsCompletePagesWithNoEligibleBooksUntilShelfCanFill() = runBlocking {
        val calls = mutableListOf<Pair<Int, String>>()
        val result = loadRecommendationPages(
            lastSuccessfulGeneration = -1, replacePool = false, seed = emptyList(),
            targetCount = 2, maxPages = 4,
            fetchPage = { page ->
                calls += page.startIndex to page.orderBy
                QueryWaveResult(
                    books = when (page.generation) {
                        0 -> listOf(book("owned-1"), book("owned-2"))
                        1 -> listOf(book("fresh-1"))
                        else -> listOf(book("fresh-2"))
                    },
                    complete = true
                )
            },
            rank = { rows -> rows.filterNot { it.id.startsWith("owned") }.distinctBy { it.id } }
        )
        assertEquals(listOf(0 to "relevance", 0 to "newest", 20 to "relevance"), calls)
        assertEquals(listOf("fresh-1", "fresh-2"), result.books.map { it.id })
        assertEquals(2, result.lastSuccessfulGeneration)
        assertFalse(result.incomplete)
        assertFalse(result.exhausted)
    }

    @Test fun partialProviderWaveDoesNotAdvanceGenerationAndCanBeRetried() = runBlocking {
        var fail = true
        val first = loadRecommendationPages(
            lastSuccessfulGeneration = -1, replacePool = false, seed = emptyList(),
            targetCount = 2, maxPages = 3,
            fetchPage = { QueryWaveResult(listOf(book("partial")), complete = false) },
            rank = { it.distinctBy { row -> row.id } }
        )
        assertEquals(-1, first.lastSuccessfulGeneration)
        assertTrue(first.incomplete)
        assertEquals(listOf("partial"), first.books.map { it.id })

        fail = false
        val retry = loadRecommendationPages(
            lastSuccessfulGeneration = first.lastSuccessfulGeneration, replacePool = false,
            seed = first.books, targetCount = 2, maxPages = 3,
            fetchPage = { page ->
                assertEquals(0, page.generation)
                QueryWaveResult(listOf(book("recovered")), complete = true)
            },
            rank = { it.distinctBy { row -> row.id } }
        )
        assertEquals(0, retry.lastSuccessfulGeneration)
        assertEquals(listOf("partial", "recovered"), retry.books.map { it.id })
        assertFalse(retry.incomplete)
    }

    @Test fun emptyRawPageMarksExhaustionInsteadOfLooping() = runBlocking {
        val result = loadRecommendationPages(
            lastSuccessfulGeneration = -1, replacePool = false, seed = emptyList(),
            targetCount = 5, maxPages = 5,
            fetchPage = { QueryWaveResult(emptyList(), complete = true) },
            rank = { it }
        )
        assertTrue(result.exhausted)
        assertEquals(0, result.pagesLoaded)
        assertEquals(-1, result.lastSuccessfulGeneration)
    }
}
