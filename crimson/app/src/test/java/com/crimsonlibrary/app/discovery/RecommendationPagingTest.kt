package com.crimsonlibrary.app.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RecommendationPagingTest {
    @Test fun eachSortOrderAdvancesIndependentlyWithoutWrappingAtThreePages() {
        val pages = (0..7).map(::recommendationPage)
        assertEquals(listOf(0, 0, 20, 20, 40, 40, 60, 60), pages.map { it.startIndex })
        assertEquals(listOf("relevance", "newest", "relevance", "newest", "relevance", "newest", "relevance", "newest"), pages.map { it.orderBy })
    }

    @Test fun failedRequestsDoNotSkipPagesAndReplacingStartsOver() {
        val lastSuccessful = 3
        val attempted = nextRecommendationGeneration(lastSuccessful, replacePool = false, hasPool = true)
        assertEquals(4, attempted)
        assertEquals(attempted, nextRecommendationGeneration(lastSuccessful, replacePool = false, hasPool = true))
        assertEquals(5, nextRecommendationGeneration(attempted, replacePool = false, hasPool = true))
        assertEquals(0, nextRecommendationGeneration(attempted, replacePool = true, hasPool = true))
        assertEquals(0, nextRecommendationGeneration(attempted, replacePool = false, hasPool = false))
    }

    @Test fun overflowIsRejectedRatherThanWrappingToAnEarlierPage() {
        assertThrows(IllegalArgumentException::class.java) { recommendationPage(Int.MAX_VALUE) }
        assertThrows(IllegalStateException::class.java) { nextRecommendationGeneration(Int.MAX_VALUE, false, true) }
    }
}
