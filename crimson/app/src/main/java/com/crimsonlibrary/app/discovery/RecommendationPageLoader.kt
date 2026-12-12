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
    val pagesLoaded: Int,
    /** Short, provider-derived reason the page was incomplete, when one is known. */
    val failureNote: String? = null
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

    // In replace mode the caller supplies a fresh seed (e.g. personalized results),
    // never the prior pool. Keep it rather than silently discarding it.
    var accumulated = seed
    var lastSuccessful = if (replacePool) -1 else lastSuccessfulGeneration
    var incomplete = false
    var exhausted = false
    var pagesLoaded = 0
    var failureNote: String? = null
    var ranked = rank(accumulated)

    while (pagesLoaded < maxPages && (ranked.size < targetCount || (targetCount > 0 && pagesLoaded == 0))) {
        val generation = nextRecommendationGeneration(lastSuccessful, replacePool && pagesLoaded == 0)
        val page = recommendationPage(generation)
        val response = try {
            fetchPage(page)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // Preserve pages already completed in this pass, but leave this generation
            // uncommitted so the next refresh retries the exact failed page.
            incomplete = true
            failureNote = (failure as? GoogleBooksException)?.userFacingNote
                ?: "Google Books could not be reached."
            break
        }
        pagesLoaded++
        accumulated = accumulated + response.books
        ranked = rank(accumulated)

        if (!response.complete) {
            incomplete = true
            failureNote = response.failureNote
            break
        }

        lastSuccessful = generation
        if (response.books.isEmpty()) {
            exhausted = true
            break
        }
    }

    return RecommendationLoadResult(ranked, lastSuccessful, incomplete, exhausted, pagesLoaded, failureNote)
}
