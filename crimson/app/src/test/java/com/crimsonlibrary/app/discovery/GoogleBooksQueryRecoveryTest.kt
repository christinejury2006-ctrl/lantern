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

    @Test fun rateLimitStopsLaterQueriesAndPreservesAlreadyFetchedBooks() = runBlocking {
        val calls = mutableListOf<String>()
        val result = searchQueryWavesDetailed(listOf("first", "limited", "must-not-run"), 0) { query ->
            calls += query
            when (query) {
                "first" -> listOf(book("partial"))
                else -> throw GoogleBooksException(
                    "Google Books request failed (HTTP 429, reason=userRateLimitExceeded).",
                    status = 429,
                    retryable = true,
                    apiReason = "userRateLimitExceeded",
                    apiKeyConfigured = false
                )
            }
        }

        assertEquals(listOf("first", "limited"), calls)
        assertEquals(listOf("partial"), result.books.map { it.id })
        assertFalse(result.complete)
        assertTrue(result.failureNote.orEmpty().contains("request-rate limit"))
    }

    @Test fun quotaReasonTakesPrecedenceOverAnEarlierTemporaryFailure() = runBlocking {
        val calls = mutableListOf<String>()
        try {
            searchQueryWavesDetailed(listOf("temporary", "quota", "must-not-run"), 0) { query ->
                calls += query
                if (query == "temporary") {
                    throw GoogleBooksException("temporary", status = 503, retryable = true)
                }
                throw GoogleBooksException(
                    "quota",
                    status = 403,
                    apiReason = "dailyLimitExceeded",
                    apiKeyConfigured = true
                )
            }
            fail("An all-failed wave must preserve the quota cause")
        } catch (expected: GoogleBooksException) {
            assertEquals(403, expected.status)
            assertEquals("dailyLimitExceeded", expected.apiReason)
            assertTrue(expected.userFacingNote.contains("API quota limit"))
        }
        assertEquals(listOf("temporary", "quota"), calls)
    }

    @Test fun rateLimitReasonAndKeyPresenceSurviveTheEmptyWaveFailure() = runBlocking {
        val calls = mutableListOf<String>()
        try {
            searchQueryWavesDetailed(listOf("limited", "must-not-run"), 0) { query ->
                calls += query
                throw GoogleBooksException(
                    "Google Books request failed (HTTP 429, reason=quotaExceeded).",
                    status = 429,
                    retryable = true,
                    retryAfterMillis = 60_000,
                    apiReason = "quotaExceeded",
                    apiKeyConfigured = true
                )
            }
            fail("An all-failed rate-limited wave must not look like exhaustion")
        } catch (expected: GoogleBooksException) {
            assertEquals(429, expected.status)
            assertEquals("quotaExceeded", expected.apiReason)
            assertTrue(expected.apiKeyConfigured)
            assertTrue(expected.retryAfterMillis == 60_000L)
            assertTrue(expected.userFacingNote.contains("API quota limit"))
            assertTrue(expected.userFacingNote.contains("sent a Books API key"))
            assertTrue(expected.userFacingNote.contains("not a guaranteed fix"))
        }
        assertEquals(listOf("limited"), calls)
    }
}
