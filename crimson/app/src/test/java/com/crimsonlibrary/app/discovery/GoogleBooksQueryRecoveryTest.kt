package com.crimsonlibrary.app.discovery

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class GoogleBooksQueryRecoveryTest {
    private fun book(id: String) = GoogleBook(
        id = id, title = "Book $id", authors = listOf("Writer $id"), description = null,
        categories = emptyList(), publishedDate = null, language = null, thumbnailUrl = null,
        previewUrl = null, infoUrl = null, pageCount = null, isEbook = false
    )

    @Test fun emptySuccessPlusFailureUsesFailurePathAndRetryCanRecover() = runBlocking {
        var available = false
        val fetch: suspend (String) -> List<GoogleBook> = { query ->
            when {
                query == "empty" -> emptyList()
                !available -> throw IOException("offline")
                else -> listOf(book("recovered"))
            }
        }
        try {
            searchQueryWaves(listOf("empty", "unavailable"), 0, fetch)
            fail("An incomplete request with no results must not appear exhausted")
        } catch (expected: GoogleBooksException) {
            assertTrue(expected.cause is IOException)
        }
        available = true
        assertEquals(listOf("recovered"), searchQueryWaves(listOf("empty", "unavailable"), 0, fetch).map { it.id })
    }

    @Test fun allSuccessfulEmptyResponsesMeanExhaustion() = runBlocking {
        assertTrue(searchQueryWaves(listOf("one", "two"), 0) { emptyList() }.isEmpty())
    }

    @Test fun partialResultsSurviveFailureAndInterleaveWithoutDuplicateIds() = runBlocking {
        val result = searchQueryWaves(listOf("first", "failure", "second"), 0) { query ->
            when (query) {
                "first" -> listOf(book("a"), book("shared"))
                "second" -> listOf(book("b"), book("shared"))
                else -> throw IOException("temporary error")
            }
        }
        assertEquals(listOf("a", "b", "shared"), result.map { it.id })
    }

    @Test fun partialWaveIsFlaggedUntilAllQueriesRecover() = runBlocking {
        var online = false
        val fetch: suspend (String) -> List<GoogleBook> = { query ->
            if (query == "offline" && !online) throw IOException("offline")
            listOf(book(query))
        }
        val partial = searchQueryWavesDetailed(listOf("online", "offline"), 0, fetch)
        assertEquals(listOf("online"), partial.books.map { it.id })
        assertFalse(partial.complete)
        online = true
        val recovered = searchQueryWavesDetailed(listOf("online", "offline"), 0, fetch)
        assertEquals(listOf("online", "offline"), recovered.books.map { it.id })
        assertTrue(recovered.complete)
    }

    @Test fun cancellationPropagatesRatherThanBeingTreatedAsOffline() = runBlocking {
        try {
            searchQueryWaves(listOf("cancelled"), 0) { throw CancellationException("cancelled") }
            fail("Expected cancellation")
        } catch (expected: CancellationException) {
            assertEquals("cancelled", expected.message)
        }
    }
}
