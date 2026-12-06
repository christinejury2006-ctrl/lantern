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
}
