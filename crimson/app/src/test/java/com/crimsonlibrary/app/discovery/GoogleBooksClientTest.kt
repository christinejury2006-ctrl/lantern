package com.crimsonlibrary.app.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleBooksClientTest {
    @Test fun personalizedFeedUsesTheBooksApiAndNigerianEnglishLocale() {
        val url = googleBooksPersonalizedRecommendationsUrl("en_NG")

        assertEquals(
            "https://www.googleapis.com/books/v1/volumes/recommended?locale=en_NG",
            url
        )
        assertFalse("The recommendation endpoint does not define maxResults pagination.", url.contains("maxResults"))
    }

    @Test fun recommendationFeedbackEncodesVolumeIdAndSupportedRating() {
        val url = googleBooksRecommendationRatingUrl("book/id with space", "NOT_INTERESTED", "en_NG")

        assertTrue(url.contains("rating=NOT_INTERESTED"))
        assertTrue(url.contains("volumeId=book%2Fid+with+space"))
        assertTrue(url.endsWith("locale=en_NG"))
    }

    @Test fun ownershipFeedbackUsesHaveItSignal() {
        val url = googleBooksRecommendationRatingUrl("volume123", "HAVE_IT", "en_NG")
        assertTrue(url.contains("rating=HAVE_IT"))
    }

    @Test fun optionalProjectKeyIsAppendedWithoutBreakingAnonymousRequests() {
        assertEquals("", apiKeyParameter(""))
        assertEquals("", apiKeyParameter("   "))
        assertTrue(apiKeyParameter("abc123").contains("&key=abc123"))
        assertTrue(googleBooksPersonalizedRecommendationsUrl("en_NG", "abc123").endsWith("&key=abc123"))
        assertTrue(googleBooksRecommendationRatingUrl("vol", "HAVE_IT", "en_NG", "abc123").contains("&key=abc123"))
    }

    @Test fun providerFailuresCarryAnActionableExplanation() {
        val rateLimited = GoogleBooksException("Google Books request failed (HTTP 429).", status = 429, retryable = true)
        assertTrue(rateLimited.retryable)
        assertTrue("Rate limiting must not be described as a user cancellation",
            rateLimited.userFacingNote.contains("rate-limiting"))
        val oauthForbidden = GoogleBooksException(
            "Google Books request failed (HTTP 403).", status = 403, booksOAuthUsed = true
        )
        assertFalse(oauthForbidden.retryable)
        assertTrue("A 403 on the personalized feed must mention its OAuth scope",
            oauthForbidden.userFacingNote.contains("OAuth"))
        assertTrue("A 403 can also be a refused API key",
            oauthForbidden.userFacingNote.contains("API key"))

        val publicForbidden = GoogleBooksException(
            "Google Books request failed (HTTP 403).", status = 403, apiKeyConfigured = true
        )
        assertTrue(publicForbidden.userFacingNote.contains("public volume search"))
        assertTrue(publicForbidden.userFacingNote.contains("API key"))
        assertFalse("Public search does not use the Books OAuth scope", publicForbidden.userFacingNote.contains("OAuth scope"))

        val dailyQuota = GoogleBooksException(
            "Google Books request failed (HTTP 403, reason=dailyLimitExceeded).",
            status = 403,
            apiReason = "dailyLimitExceeded",
            apiKeyConfigured = true
        )
        assertTrue(dailyQuota.userFacingNote.contains("API quota limit"))
        assertTrue(dailyQuota.userFacingNote.contains("new key is not a guaranteed fix"))

        val oauthUnauthorized = GoogleBooksException(
            "Google Books request failed (HTTP 401).", status = 401, booksOAuthUsed = true
        )
        assertTrue("A personalized 401 is an OAuth credential problem",
            oauthUnauthorized.userFacingNote.contains("OAuth scope"))
        val publicUnauthorized = GoogleBooksException(
            "Google Books request failed (HTTP 401).", status = 401
        )
        assertFalse("A public-search 401 should not suggest reconnecting OAuth",
            publicUnauthorized.userFacingNote.contains("OAuth scope"))
        val server = GoogleBooksException("Google Books request failed (HTTP 503).", status = 503, retryable = true)
        assertTrue(server.userFacingNote.contains("temporary"))
    }

    @Test fun androidKeyRestrictionHeadersCarryPackageAndCert() {
        val headers = androidAttestationHeaders("com.crimsonlibrary.app", "ab:cd:ef:01")
        assertEquals("com.crimsonlibrary.app", headers["X-Android-Package"])
        assertEquals("ABCDEF01", headers["X-Android-Cert"])
    }

    @Test fun androidKeyRestrictionHeadersSkipBlankValues() {
        assertTrue(androidAttestationHeaders("", "").isEmpty())
        assertEquals(
            mapOf("X-Android-Package" to "com.crimsonlibrary.app"),
            androidAttestationHeaders("com.crimsonlibrary.app", "")
        )
    }
}
