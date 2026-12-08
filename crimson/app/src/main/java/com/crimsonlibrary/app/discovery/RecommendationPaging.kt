package com.crimsonlibrary.app.discovery

/** Each sort order has its own sequence of non-overlapping Google Books offsets. */
internal data class RecommendationPage(val generation: Int, val startIndex: Int, val orderBy: String)

internal fun recommendationPage(generation: Int): RecommendationPage {
    require(generation >= 0)
    val offset = (generation.toLong() / 2L) * 20L
    require(offset <= Int.MAX_VALUE) { "No further recommendation pages are available." }
    return RecommendationPage(generation, offset.toInt(), if (generation % 2 == 0) "relevance" else "newest")
}

/** Call only after successful publication; a failed request retries the same generation. */
internal fun nextRecommendationGeneration(lastSuccessful: Int, replacePool: Boolean, hasPool: Boolean): Int {
    require(lastSuccessful >= 0)
    if (replacePool || !hasPool) return 0
    check(lastSuccessful < Int.MAX_VALUE) { "No further recommendation pages are available." }
    return lastSuccessful + 1
}
