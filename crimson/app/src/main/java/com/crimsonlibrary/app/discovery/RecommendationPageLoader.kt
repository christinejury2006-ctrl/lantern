package com.crimsonlibrary.app.discovery

/**
 * Loads enough eligible recommendations to fill the visible shelf, skipping pages whose raw
 * results are all filtered out. An incomplete provider wave is retained for display but is
 * deliberately not committed as a successful generation, so the next retry requests it again.
 */
internal data class RecommendationLoadResult(
    val books: List<GoogleBook>,
    val lastSuccessfulGeneration: Int,
    val incomplete: Boolean,
    val exhausted: Boolean,
    val pagesLoaded: Int
)

internal suspend fun loadRecommendationPages(
    lastSuccessfulGeneration: Int,
    replacePool: Boolean,
    seed: List<GoogleBook>,
    targetCount: Int,
    maxPages: Int = 6,
    fetchPage: suspend (RecommendationPage) -> QueryWaveResult,
    rank: (List<GoogleBook>) -> List<GoogleBook>
): RecommendationLoadResult {
    require(lastSuccessfulGeneration >= -1)
    require(targetCount >= 0)
    require(maxPages >= 1)

    var accumulated = if (replacePool) emptyList() else seed
    var lastSuccessful = if (replacePool) -1 else lastSuccessfulGeneration
    var incomplete = false
    var exhausted = false
    var pagesLoaded = 0
    var ranked = rank(accumulated)

    while (pagesLoaded < maxPages && ranked.size < targetCount) {
        val generation = nextRecommendationGeneration(lastSuccessful, replacePool && pagesLoaded == 0)
        val page = recommendationPage(generation)
        val response = fetchPage(page)
        pagesLoaded++
        accumulated = accumulated + response.books
        ranked = rank(accumulated)

        if (!response.complete) {
            incomplete = true
            break
        }

        lastSuccessful = generation
        if (response.books.isEmpty()) {
            exhausted = true
            break
        }
    }

    return RecommendationLoadResult(ranked, lastSuccessful, incomplete, exhausted, pagesLoaded)
}
