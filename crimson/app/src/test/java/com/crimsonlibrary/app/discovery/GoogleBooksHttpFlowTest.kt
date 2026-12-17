package com.crimsonlibrary.app.discovery

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class GoogleBooksHttpFlowTest {
    @Test fun publicSearchSendsOptionalKeyAndAndroidRestrictionHeadersWithoutOAuthToken() = runBlocking {
        val requests = mutableListOf<StubConnection>()
        val urls = mutableListOf<URL>()
        val client = GoogleBooksClient(
            apiKey = "test-key-123",
            androidHeaders = { androidAttestationHeaders("com.crimsonlibrary.app", "ab:cd:ef") },
            connectionFactory = { url ->
                urls += url
                StubConnection(url, 200, BOOK_RESPONSE).also(requests::add)
            }
        )

        val result = client.search("subject:Fantasy", maxResults = 5)

        assertEquals(listOf("book-1"), result.map { it.id })
        assertTrue(urls.single().query.contains("q=subject%3AFantasy"))
        assertTrue(urls.single().query.contains("key=test-key-123"))
        assertEquals("com.crimsonlibrary.app", requests.single().getRequestProperty("X-Android-Package"))
        assertEquals("ABCDEF", requests.single().getRequestProperty("X-Android-Cert"))
        assertNull("Public volume search is not authenticated by the Books OAuth session.",
            requests.single().getRequestProperty("Authorization"))
    }

    @Test fun anonymous429SurfacesGoogleReasonAndDoesNotRetryWithoutRetryAfter() = runBlocking {
        val calls = mutableListOf<URL>()
        val client = GoogleBooksClient(
            apiKey = "",
            maxAttempts = 3,
            connectionFactory = { url ->
                calls += url
                StubConnection(url, 429, RATE_LIMIT_RESPONSE)
            }
        )

        val failure = try {
            client.search("subject:Fantasy")
            throw AssertionError("Expected an HTTP 429")
        } catch (expected: GoogleBooksException) {
            expected
        }

        assertEquals(1, calls.size)
        assertEquals(429, failure.status)
        assertEquals("userRateLimitExceeded", failure.apiReason)
        assertFalse(failure.apiKeyConfigured)
        assertFalse(failure.booksOAuthUsed)
        assertTrue(failure.userFacingNote.contains("request-rate limit"))
        assertTrue(failure.userFacingNote.contains("anonymous public search"))
        assertTrue(failure.userFacingNote.contains("does not confirm the limiting quota scope"))
        assertFalse(failure.userFacingNote.contains("network/IP"))
        assertTrue(failure.userFacingNote.contains("public search did not use a Books OAuth token"))
    }

    @Test fun oauth429IsNotDescribedAsAnonymousPublicSearch() = runBlocking {
        val requests = mutableListOf<StubConnection>()
        val client = GoogleBooksClient(
            apiKey = "",
            connectionFactory = { url ->
                StubConnection(url, 429, RATE_LIMIT_RESPONSE).also(requests::add)
            }
        )

        val failure = try {
            client.personalizedRecommendations("books-oauth-token")
            throw AssertionError("Expected an HTTP 429")
        } catch (expected: GoogleBooksException) {
            expected
        }

        assertTrue(failure.booksOAuthUsed)
        assertFalse(failure.apiKeyConfigured)
        assertEquals("Bearer books-oauth-token", requests.single().getRequestProperty("Authorization"))
        assertTrue(failure.userFacingNote.contains("used Books sign-in OAuth"))
        assertTrue(failure.userFacingNote.contains("public volume searches do not use that bearer token"))
        assertFalse(failure.userFacingNote.contains("anonymous public-search requests"))
        assertFalse(failure.message.orEmpty().contains("retry later"))
    }

    @Test fun forbiddenDailyQuotaReasonIsSurfacedAsQuotaRatherThanKeyRestriction() = runBlocking {
        val client = GoogleBooksClient(
            apiKey = "",
            connectionFactory = { url -> StubConnection(url, 403, DAILY_QUOTA_RESPONSE) }
        )

        val failure = try {
            client.search("subject:Fantasy")
            throw AssertionError("Expected an HTTP 403")
        } catch (expected: GoogleBooksException) {
            expected
        }

        assertEquals(403, failure.status)
        assertEquals("dailyLimitExceeded", failure.apiReason)
        assertFalse(failure.retryable)
        assertTrue(failure.userFacingNote.contains("API quota limit"))
        assertFalse(failure.userFacingNote.contains("Check that the Books API is enabled"))
    }

    @Test fun configuredKey429ReportsQuotaAndWaitWithoutIncludingTheKey() = runBlocking {
        val privateLookingTestValue = "AIzaTestValueNotForOutput"
        val calls = mutableListOf<URL>()
        val client = GoogleBooksClient(
            apiKey = privateLookingTestValue,
            maxAttempts = 3,
            connectionFactory = { url ->
                calls += url
                StubConnection(url, 429, QUOTA_RESPONSE, mapOf("Retry-After" to "60"))
            }
        )

        val failure = try {
            client.search("subject:Fantasy")
            throw AssertionError("Expected an HTTP 429")
        } catch (expected: GoogleBooksException) {
            expected
        }

        assertEquals(1, calls.size)
        assertTrue(calls.single().query.contains("key=$privateLookingTestValue"))
        assertEquals(60_000L, failure.retryAfterMillis)
        assertEquals("quotaExceeded", failure.apiReason)
        assertTrue(failure.apiKeyConfigured)
        assertFalse(failure.booksOAuthUsed)
        assertFalse(failure.message.orEmpty().contains(privateLookingTestValue))
        assertTrue(failure.userFacingNote.contains("API quota limit"))
        assertTrue(failure.userFacingNote.contains("sent a Books API key"))
        assertTrue(failure.userFacingNote.contains("not a guaranteed fix"))
    }

    @Test fun shortExplicitRetryAfterIsRetriedOnlyOnce() = runBlocking {
        val calls = mutableListOf<URL>()
        var attempt = 0
        val client = GoogleBooksClient(
            maxAttempts = 4,
            connectionFactory = { url ->
                calls += url
                attempt++
                if (attempt == 1) StubConnection(url, 429, RATE_LIMIT_RESPONSE, mapOf("Retry-After" to "0"))
                else StubConnection(url, 200, BOOK_RESPONSE)
            }
        )

        assertEquals(listOf("book-1"), client.search("subject:Fantasy").map { it.id })
        assertEquals("One short server-directed retry is allowed.", 2, calls.size)
    }

    @Test fun feedback429KeepsOAuthAndKeyAttributionWithoutEchoingTheResponseBody() = runBlocking {
        val privateLookingTestValue = "AIzaFeedbackTestValue"
        val requests = mutableListOf<StubConnection>()
        val client = GoogleBooksClient(
            apiKey = privateLookingTestValue,
            connectionFactory = { url ->
                StubConnection(url, 429, QUOTA_RESPONSE, mapOf("Retry-After" to "1")).also(requests::add)
            }
        )

        val failure = try {
            client.rateRecommendation("books-oauth-token", "book-1", "HAVE_IT")
            throw AssertionError("Expected an HTTP 429")
        } catch (expected: GoogleBooksException) {
            expected
        }

        assertEquals("POST", requests.single().requestMethod)
        assertEquals("Bearer books-oauth-token", requests.single().getRequestProperty("Authorization"))
        assertTrue(requests.single().url.query.contains("key=$privateLookingTestValue"))
        assertTrue(failure.apiKeyConfigured)
        assertTrue(failure.booksOAuthUsed)
        assertEquals("quotaExceeded", failure.apiReason)
        assertEquals(1_000L, failure.retryAfterMillis)
        assertFalse(failure.message.orEmpty().contains(privateLookingTestValue))
        assertFalse(failure.message.orEmpty().contains("quota full"))
        assertTrue(failure.userFacingNote.contains("This Books recommendation request used OAuth"))
    }

    @Test fun retryAfterParsesSecondsDatesAndBoundsUnreasonableValues() {
        assertEquals(2_000L, googleBooksRetryAfterMillis("2", nowMillis = 0L))
        assertEquals(5_000L, googleBooksRetryAfterMillis("Thu, 01 Jan 1970 00:00:05 GMT", nowMillis = 0L))
        assertEquals(86_400_000L, googleBooksRetryAfterMillis("90000", nowMillis = 0L))
        assertNull(googleBooksRetryAfterMillis("not-a-retry-time", nowMillis = 0L))
    }

    @Test fun apiErrorParserReturnsReasonCodeButNotResponseMessage() {
        assertEquals("dailyLimitExceeded", googleBooksApiErrorReason(
            """{"error":{"errors":[{"reason":"dailyLimitExceeded","message":"private response detail"}],"code":403}}"""
        ))
        assertNull(googleBooksApiErrorReason("not-json"))
    }

    private class StubConnection(
        url: URL,
        private val status: Int,
        private val body: String,
        private val responseHeaders: Map<String, String> = emptyMap()
    ) : HttpURLConnection(url) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy(): Boolean = false
        override fun getResponseCode(): Int = status
        override fun getInputStream(): InputStream = ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
        override fun getErrorStream(): InputStream? = if (status in 200..299) null
            else ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
        override fun getHeaderField(name: String?): String? = responseHeaders.entries
            .firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
    }

    private companion object {
        const val BOOK_RESPONSE = """{"items":[{"id":"book-1","volumeInfo":{"title":"The Book","authors":["Writer"]}}]}"""
        const val RATE_LIMIT_RESPONSE = """{"error":{"errors":[{"reason":"userRateLimitExceeded","message":"retry later"}],"code":429}}"""
        const val QUOTA_RESPONSE = """{"error":{"errors":[{"reason":"quotaExceeded","message":"quota full"}],"code":429}}"""
        const val DAILY_QUOTA_RESPONSE = """{"error":{"errors":[{"reason":"dailyLimitExceeded","message":"daily limit reached"}],"code":403}}"""
    }
}
