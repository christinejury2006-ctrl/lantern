package com.crimsonlibrary.app.discovery

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Public Google Books volume metadata. A preview URL is not a download entitlement. */
data class GoogleBook(
    val id: String,
    val title: String,
    val authors: List<String>,
    val description: String?,
    val categories: List<String>,
    val publishedDate: String?,
    val language: String?,
    val thumbnailUrl: String?,
    val previewUrl: String?,
    val infoUrl: String?,
    val pageCount: Int?,
    val isEbook: Boolean,
    val averageRating: Float = 0f,
    val ratingsCount: Int = 0,
    val isbn: String? = null,
    val canonicalUrl: String? = null,
    val publicDomain: Boolean = false,
    val recommendationExplanation: String? = null
)

class GoogleBooksException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Empty responses alone mean exhaustion. If a query failed and all successful queries were
 * empty, the missing response could have contained results: preserve the offline fallback.
 */
internal data class QueryWaveResult(val books: List<GoogleBook>, val complete: Boolean)

internal suspend fun searchQueryWaves(
    queries: List<String>,
    waveDelayMillis: Long = 280,
    fetch: suspend (String) -> List<GoogleBook>
): List<GoogleBook> = searchQueryWavesDetailed(queries, waveDelayMillis, fetch).books

internal suspend fun searchQueryWavesDetailed(
    queries: List<String>,
    waveDelayMillis: Long = 280,
    fetch: suspend (String) -> List<GoogleBook>
): QueryWaveResult {
    val results = mutableListOf<List<GoogleBook>>()
    val failures = mutableListOf<Throwable>()
    queries.chunked(3).forEachIndexed { wave, group ->
        if (wave > 0 && waveDelayMillis > 0) delay(waveDelayMillis)
        val batch = coroutineScope {
            group.map { query ->
                async {
                    try {
                        Result.success(fetch(query))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Result.failure(failure)
                    }
                }
            }.awaitAll()
        }
        batch.forEach { result ->
            result.onSuccess { results.add(it) }.onFailure { failures.add(it) }
        }
    }
    if (failures.isNotEmpty() && results.all { it.isEmpty() }) {
        throw GoogleBooksException("Could not load Google Books results. Check your connection and try again.", failures.first())
    }
    return QueryWaveResult(DiscoveryEligibility.interleave(results), failures.isEmpty())
}

internal fun googleBooksPersonalizedRecommendationsUrl(locale: String): String =
    "https://www.googleapis.com/books/v1/volumes/recommended?locale=" +
        URLEncoder.encode(locale, Charsets.UTF_8.name())

internal fun googleBooksRecommendationRatingUrl(volumeId: String, rating: String, locale: String): String =
    "https://www.googleapis.com/books/v1/volumes/recommended/rate?rating=" +
        URLEncoder.encode(rating, Charsets.UTF_8.name()) +
        "&volumeId=" + URLEncoder.encode(volumeId, Charsets.UTF_8.name()) +
        "&locale=" + URLEncoder.encode(locale, Charsets.UTF_8.name())

/** Public metadata discovery. It does not require Drive authorization or upload private reading data. */
class GoogleBooksClient(
    private val connectTimeoutMillis: Int = 8_000,
    private val readTimeoutMillis: Int = 12_000
) {
    suspend fun searchSubjects(
        subjects: List<String>,
        maxResultsPerSubject: Int = 20,
        language: String = "en",
        startIndex: Int = 0,
        orderBy: String = "relevance"
    ): List<GoogleBook> = searchQueries(
        subjects.map { "subject:\"$it\"" },
        maxResultsPerQuery = maxResultsPerSubject,
        language = language,
        startIndex = startIndex,
        orderBy = orderBy
    )

    /** Runs the exact query recipes from Lore's genre catalog, including custom romance subgenres. */
    suspend fun searchQueries(
        queries: List<String>,
        maxResultsPerQuery: Int = 20,
        language: String = "en",
        startIndex: Int = 0,
        orderBy: String = "relevance"
    ): List<GoogleBook> = searchQueryPage(queries, maxResultsPerQuery, language, startIndex, orderBy).books

    internal suspend fun searchQueryPage(
        queries: List<String>, maxResultsPerQuery: Int = 20, language: String = "en",
        startIndex: Int = 0, orderBy: String = "relevance"
    ): QueryWaveResult = withContext(Dispatchers.IO) {
        val cleanQueries = queries.map(String::trim).filter(String::isNotEmpty).distinct()
        if (cleanQueries.isEmpty()) return@withContext QueryWaveResult(emptyList(), true)
        require(maxResultsPerQuery in 1..40) { "maxResultsPerQuery must be between 1 and 40" }
        require(orderBy == "relevance" || orderBy == "newest") { "orderBy must be relevance or newest" }

        searchQueryWavesDetailed(cleanQueries) { query ->
            fetchQuery(query, maxResultsPerQuery, language, startIndex, orderBy)
        }
    }

    suspend fun search(query: String, maxResults: Int = 20, language: String = "en"): List<GoogleBook> =
        withContext(Dispatchers.IO) {
            val cleanQuery = query.trim()
            if (cleanQuery.isEmpty()) return@withContext emptyList()
            require(maxResults in 1..40) { "maxResults must be between 1 and 40" }
            requestVolumes("q=" + encode(cleanQuery), maxResults, language)
        }

    /** Uses Google's account-specific Books For You recommendation feed. */
    suspend fun personalizedRecommendations(
        accessToken: String,
        locale: String = "en_NG"
    ): List<GoogleBook> = withContext(Dispatchers.IO) {
        require(accessToken.isNotBlank()) { "Connect Google Books to load personalized recommendations." }
        requestVolumes(
            query = "",
            maxResults = 40,
            language = "en",
            endpoint = "volumes/recommended",
            bearerToken = accessToken,
            locale = locale
        )
    }

    /** Sends Google's supported feedback signal so future recommendations can learn from it. */
    suspend fun rateRecommendation(
        accessToken: String,
        volumeId: String,
        rating: String,
        locale: String = "en_NG"
    ) = withContext(Dispatchers.IO) {
        require(accessToken.isNotBlank())
        require(volumeId.isNotBlank())
        require(rating == "HAVE_IT" || rating == "NOT_INTERESTED")
        val url = URL(googleBooksRecommendationRatingUrl(volumeId, rating, locale))
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer " + accessToken)
            setRequestProperty("User-Agent", "CrimsonLibrary/1.0")
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                val message = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw GoogleBooksException("Google Books feedback failed (HTTP " + status + "). " + message.take(240))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: GoogleBooksException) {
            throw failure
        } catch (failure: Exception) {
            throw GoogleBooksException("Could not send Google Books recommendation feedback.", failure)
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchQuery(
        query: String,
        maxResults: Int,
        language: String,
        startIndex: Int,
        orderBy: String
    ): List<GoogleBook> = requestVolumes(
        "q=" + encode(query),
        maxResults,
        language,
        startIndex,
        orderBy
    )

    private fun requestVolumes(
        query: String,
        maxResults: Int,
        language: String,
        startIndex: Int = 0,
        orderBy: String = "relevance",
        endpoint: String = "volumes",
        bearerToken: String? = null,
        locale: String = "en_US"
    ): List<GoogleBook> {
        val parameters = if (endpoint == "volumes/recommended") {
            "locale=" + encode(locale)
        } else {
            query + "&maxResults=" + maxResults +
                "&startIndex=" + startIndex.coerceAtLeast(0) +
                "&orderBy=" + encode(orderBy) +
                "&printType=books&langRestrict=" + encode(language)
        }
        val url = URL(
            if (endpoint == "volumes/recommended") googleBooksPersonalizedRecommendationsUrl(locale)
            else "https://www.googleapis.com/books/v1/" + endpoint + "?" + parameters
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "CrimsonLibrary/1.0")
            bearerToken?.let { setRequestProperty("Authorization", "Bearer " + it) }
        }
        return try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw GoogleBooksException("Google Books request failed (HTTP " + status + ").")
            val items = JSONObject(body).optJSONArray("items") ?: return emptyList()
            buildList {
                for (index in 0 until items.length()) {
                    val item = items.optJSONObject(index) ?: continue
                    val volume = item.optJSONObject("volumeInfo") ?: continue
                    val id = item.optString("id").trim()
                    if (id.isEmpty()) continue
                    val title = volume.optString("title").trim().ifEmpty { "Untitled" }
                    val authors = volume.optJSONArray("authors")?.let { array ->
                        (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
                    }.orEmpty()
                    val categories = volume.optJSONArray("categories")?.let { array ->
                        (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
                    }.orEmpty()
                    val identifiers = volume.optJSONArray("industryIdentifiers")
                    var isbn: String? = null
                    if (identifiers != null) {
                        for (i in 0 until identifiers.length()) {
                            val row = identifiers.optJSONObject(i) ?: continue
                            val identifier = row.optString("identifier").trim()
                            if (identifier.isEmpty()) continue
                            when (row.optString("type")) {
                                "ISBN_13" -> { isbn = identifier; break }
                                "ISBN_10" -> if (isbn == null) isbn = identifier
                            }
                        }
                    }
                    val imageLinks = volume.optJSONObject("imageLinks")
                    val saleInfo = item.optJSONObject("saleInfo")
                    val accessInfo = item.optJSONObject("accessInfo")
                    add(GoogleBook(
                        id = id,
                        title = title,
                        authors = authors,
                        description = volume.optString("description").takeIf(String::isNotBlank),
                        categories = categories,
                        publishedDate = volume.optString("publishedDate").takeIf(String::isNotBlank),
                        language = volume.optString("language").takeIf(String::isNotBlank),
                        thumbnailUrl = imageLinks?.optString("thumbnail")?.takeIf(String::isNotBlank)
                            ?.let(::https),
                        previewUrl = volume.optString("previewLink").takeIf(String::isNotBlank)?.let(::https),
                        infoUrl = volume.optString("infoLink").takeIf(String::isNotBlank)?.let(::https),
                        pageCount = volume.optInt("pageCount").takeIf { it > 0 },
                        isEbook = saleInfo?.optString("isEbook") == "true",
                        averageRating = volume.optDouble("averageRating", 0.0).toFloat(),
                        ratingsCount = volume.optInt("ratingsCount", 0),
                        isbn = isbn,
                        canonicalUrl = volume.optString("canonicalVolumeLink").takeIf(String::isNotBlank)?.let(::https),
                        publicDomain = accessInfo?.optBoolean("publicDomain", false) == true,
                        recommendationExplanation = item.optJSONObject("recommendedInfo")
                            ?.optString("explanation")?.takeIf(String::isNotBlank)
                    ))
                }
            }
        } catch (error: GoogleBooksException) {
            throw error
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw GoogleBooksException("Could not load Google Books results. Check your connection and try again.", error)
        } finally {
            connection.disconnect()
        }
    }

    private fun https(value: String): String =
        if (value.startsWith("http://")) "https://" + value.removePrefix("http://") else value

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
}
