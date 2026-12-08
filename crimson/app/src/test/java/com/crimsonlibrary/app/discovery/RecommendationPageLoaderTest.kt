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
        val first = loadRecommendationPages(
            lastSuccessfulGeneration = -1, replacePool = false, seed = emptyList(),
            targetCount = 2, maxPages = 3,
            fetchPage = { QueryWaveResult(listOf(book("partial")), complete = false) },
            rank = { it.distinctBy { row -> row.id } }
        )
        assertEquals(-1, first.lastSuccessfulGeneration)
        assertTrue(first.incomplete)
        assertEquals(listOf("partial"), first.books.map { it.id })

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

    @Test fun laterPageFailureKeepsEarlierCompleteResultsAndRetriesFailedGeneration() = runBlocking {
        val first = loadRecommendationPages(
            lastSuccessfulGeneration = -1, replacePool = false, seed = emptyList(),
            targetCount = 3, maxPages = 4,
            fetchPage = { page ->
                if (page.generation == 0) QueryWaveResult(listOf(book("one")), complete = true)
                else throw java.io.IOException("temporary outage")
            },
            rank = { it.distinctBy { row -> row.id } }
        )
        assertEquals(listOf("one"), first.books.map { it.id })
        assertEquals(0, first.lastSuccessfulGeneration)
        assertTrue(first.incomplete)

        val retry = loadRecommendationPages(
            lastSuccessfulGeneration = first.lastSuccessfulGeneration, replacePool = false,
            seed = first.books, targetCount = 3, maxPages = 2,
            fetchPage = { page ->
                assertEquals(1, page.generation)
                QueryWaveResult(listOf(book("two")), complete = true)
            },
            rank = { it.distinctBy { row -> row.id } }
        )
        assertEquals(listOf("one", "two"), retry.books.map { it.id })
        assertEquals(1, retry.lastSuccessfulGeneration)
    }

    @Test fun emptyRawPageMarksExhaustionInsteadOfLooping() = runBlocking {
        val result = loadRecommendationPages(
            lastSuccessfulGeneration = -1, replacePool = false, seed = emptyList(),
            targetCount = 5, maxPages = 5,
            fetchPage = { QueryWaveResult(emptyList(), complete = true) },
            rank = { it }
        )
        assertTrue(result.exhausted)
        assertEquals(1, result.pagesLoaded)
        assertEquals(0, result.lastSuccessfulGeneration)
    }
}
