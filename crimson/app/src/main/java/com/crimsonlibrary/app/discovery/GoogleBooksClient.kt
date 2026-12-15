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

class GoogleBooksException(
    message: String,
    cause: Throwable? = null,
    /** HTTP status when a response was received, otherwise null. */
    val status: Int? = null,
    /** 429 and 5xx are worth retrying; 4xx client errors are not. */
    val retryable: Boolean = false,
    /** Server-provided Retry-After in milliseconds, when present. */
    val retryAfterMillis: Long? = null
) : IOException(message, cause) {
    /** Short, user-facing explanation of why discovery was incomplete. */
    val userFacingNote: String
        get() = when {
            status == 429 -> "Google Books is rate-limiting searches right now."
            status != null && status in 500..599 -> "Google Books returned a temporary server error."
            status == 401 ->
                "Google Books rejected the request credentials. Personalized recommendations need the Books OAuth scope; reconnect Google Books and try again."
            status == 403 ->
                "Google Books rejected the request. Check this build's Google Books configuration: an API key can be refused by key restrictions, and personalized recommendations need the Books OAuth scope."
            else -> message ?: "A Google Books search could not be completed."
        }
}

/**
 * Empty responses alone mean exhaustion. If a query failed and all successful queries were
 * empty, the missing response could have contained results: preserve the offline fallback.
 */
internal data class QueryWaveResult(
    val books: List<GoogleBook>,
    val complete: Boolean,
    /** Number of query failures in this page. */
    val failedQueries: Int = 0,
    /** Short explanation of the first failure, safe to show in the Reading Nook. */
    val failureNote: String? = null
)

internal suspend fun searchQueryWaves(
    queries: List<String>,
    waveDelayMillis: Long = 350,
    fetch: suspend (String) -> List<GoogleBook>
): List<GoogleBook> = searchQueryWavesDetailed(queries, waveDelayMillis, fetch).books

internal suspend fun searchQueryWavesDetailed(
    queries: List<String>,
    waveDelayMillis: Long = 350,
    fetch: suspend (String) -> List<GoogleBook>
): QueryWaveResult {
    val results = mutableListOf<List<GoogleBook>>()
    val failures = mutableListOf<Throwable>()
    // Two concurrent queries per wave instead of three: the anonymous Google Books quota
    // (no API key configured) rate-limits bursts, and a 429 wave used to be reported as
    // "some searches failed" even though the connection was fine.
    queries.chunked(2).forEachIndexed { wave, group ->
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
    val failureNote = failures.firstOrNull()?.let { failure ->
        (failure as? GoogleBooksException)?.userFacingNote ?: "A Google Books search could not be completed."
    }
    if (failures.isNotEmpty() && results.all { it.isEmpty() }) {
        throw GoogleBooksException("Could not load Google Books results. Check your connection and try again.",
            failures.first(), (failures.first() as? GoogleBooksException)?.status,
            (failures.first() as? GoogleBooksException)?.retryable ?: true)
    }
    return QueryWaveResult(DiscoveryEligibility.interleave(results), failures.isEmpty(), failures.size, failureNote)
}

internal fun googleBooksPersonalizedRecommendationsUrl(locale: String, apiKey: String = ""): String =
    "https://www.googleapis.com/books/v1/volumes/recommended?locale=" +
        URLEncoder.encode(locale, Charsets.UTF_8.name()) +
        apiKeyParameter(apiKey)

internal fun googleBooksRecommendationRatingUrl(volumeId: String, rating: String, locale: String, apiKey: String = ""): String =
    "https://www.googleapis.com/books/v1/volumes/recommended/rate?rating=" +
        URLEncoder.encode(rating, Charsets.UTF_8.name()) +
        "&volumeId=" + URLEncoder.encode(volumeId, Charsets.UTF_8.name()) +
        "&locale=" + URLEncoder.encode(locale, Charsets.UTF_8.name()) +
        apiKeyParameter(apiKey)

/** Anonymous quota is per IP; an optional project key attributes traffic to Crimson's project. */
internal fun apiKeyParameter(apiKey: String): String =
    if (apiKey.isBlank()) "" else "&key=" + URLEncoder.encode(apiKey, Charsets.UTF_8.name())

/**
 * Headers that let a Google API key restricted to Android applications work with this client.
 *
 * Restricting an API key to an Android app requires every request to carry `X-Android-Package`
 * and `X-Android-Cert` (the signing certificate's SHA-1, uppercase hex without separators).
 * Google's client libraries add them automatically; this client talks to the Books API over
 * plain HttpURLConnection, so it must add them itself — without them a correctly restricted
 * key is refused no matter how the key is configured. These headers are self-asserted: key
 * restrictions are deterrence, not cryptographic proof of the calling app.
 */
internal fun androidAttestationHeaders(packageName: String, certSha1Hex: String): Map<String, String> {
    val headers = mutableMapOf<String, String>()
    if (packageName.isNotBlank()) headers["X-Android-Package"] = packageName.trim()
    if (certSha1Hex.isNotBlank()) {
        headers["X-Android-Cert"] = certSha1Hex.trim().replace(":", "").uppercase()
    }
    return headers
}

/** Package name and signing-certificate SHA-1 for [androidAttestationHeaders], from the live install. */
fun googleBooksAndroidHeaders(context: android.content.Context): Map<String, String> {
    val packageInfo = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            context.packageManager.getPackageInfo(
                context.packageName,
                android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(
                context.packageName,
                android.content.pm.PackageManager.GET_SIGNATURES
            )
        }
    }.getOrNull()
    val signatures = if (android.os.Build.VERSION.SDK_INT >= 28) {
        packageInfo?.signingInfo?.apkContentsSigners
    } else {
        @Suppress("DEPRECATION")
        packageInfo?.signatures
    }
    val sha1 = signatures?.firstOrNull()?.let { signature ->
        java.security.MessageDigest.getInstance("SHA-1").digest(signature.toByteArray())
            .joinToString("") { "%02X".format(it) }
    }.orEmpty()
    return androidAttestationHeaders(context.packageName, sha1)
}

/** Public metadata discovery. It does not require Drive authorization or upload private reading data. */
class GoogleBooksClient(
    private val connectTimeoutMillis: Int = 8_000,
    private val readTimeoutMillis: Int = 12_000,
    /**
     * Optional Google Books API key. Empty means anonymous requests, which share a per-IP
     * quota and are the most common cause of HTTP 429 waves on a mobile network. Supply it
     * with -PcrimsonGoogleBooksApiKey=... or CRIMSON_GOOGLE_BOOKS_API_KEY; it is never stored
     * in the repository.
     */
    private val apiKey: String = defaultGoogleBooksApiKey(),
    /** 429/5xx retries. Three attempts with backoff avoids showing a transient failure. */
    private val maxAttempts: Int = 3,
    /**
     * Android key-restriction headers applied to every request (see [androidAttestationHeaders]).
     * Defaults to none for plain-JVM callers; production passes [googleBooksAndroidHeaders].
     */
    private val androidHeaders: () -> Map<String, String> = { emptyMap() }
) {
    companion object {
        fun defaultGoogleBooksApiKey(): String =
            runCatching { com.crimsonlibrary.app.BuildConfig.GOOGLE_BOOKS_API_KEY }.getOrDefault("")
    }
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
        val url = URL(googleBooksRecommendationRatingUrl(volumeId, rating, locale, apiKey))
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer " + accessToken)
            setRequestProperty("User-Agent", "CrimsonLibrary/1.0")
            androidHeaders().forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                val message = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw GoogleBooksException("Google Books feedback failed (HTTP " + status + "). " + message.take(240),
                    null, status, retryable = status == 429 || status in 500..599)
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
        var attempt = 0
        while (true) {
            attempt++
            try {
                return requestVolumesOnce(query, maxResults, language, startIndex, orderBy, endpoint, bearerToken, locale)
            } catch (failure: GoogleBooksException) {
                if (!failure.retryable || attempt >= maxAttempts) throw failure
                val backoff = failure.retryAfterMillis?.coerceIn(250L, 3_000L)
                    ?: (350L * (1L shl (attempt - 1)) + (attempt * 97L))
                Thread.sleep(backoff)
            }
        }
    }

    private fun requestVolumesOnce(
        query: String,
        maxResults: Int,
        language: String,
        startIndex: Int,
        orderBy: String,
        endpoint: String,
        bearerToken: String?,
        locale: String
    ): List<GoogleBook> {
        val parameters = if (endpoint == "volumes/recommended") {
            "locale=" + encode(locale) + apiKeyParameter(apiKey)
        } else {
            query + "&maxResults=" + maxResults +
                "&startIndex=" + startIndex.coerceAtLeast(0) +
                "&orderBy=" + encode(orderBy) +
                "&printType=books&langRestrict=" + encode(language) +
                apiKeyParameter(apiKey)
        }
        val url = URL(
            if (endpoint == "volumes/recommended") googleBooksPersonalizedRecommendationsUrl(locale, apiKey)
            else "https://www.googleapis.com/books/v1/" + endpoint + "?" + parameters
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "CrimsonLibrary/1.0")
            bearerToken?.let { setRequestProperty("Authorization", "Bearer " + it) }
            androidHeaders().forEach { (name, value) -> setRequestProperty(name, value) }
        }
        return try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                // Keep the first bytes of Google's error body: it names the real cause
                // (quota exceeded, API not enabled, invalid key) instead of "some searches
                // failed" with no explanation.
                val detail = body.take(240).replace(Regex("\\s+"), " ").trim()
                val retryAfter = connection.getHeaderField("Retry-After")?.let { retryAfterMillis(it) }
                throw GoogleBooksException(
                    "Google Books request failed (HTTP " + status + ")." + (if (detail.isBlank()) "" else " " + detail),
                    null, status,
                    retryable = status == 429 || status in 500..599,
                    retryAfterMillis = retryAfter
                )
            }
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
            throw GoogleBooksException("Could not load Google Books results. Check your connection and try again.",
                error, retryable = error is IOException)
        } finally {
            connection.disconnect()
        }
    }

    /** Parses an HTTP Retry-After value given in seconds (the only form Google uses). */
    private fun retryAfterMillis(value: String): Long? = value.toLongOrNull()?.coerceIn(0L, 5L)?.times(1000L)

    private fun https(value: String): String =
        if (value.startsWith("http://")) "https://" + value.removePrefix("http://") else value

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
}
