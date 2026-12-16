package com.crimsonlibrary.app.discovery

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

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
    val retryAfterMillis: Long? = null,
    /** Google's structured error reason, when the response includes one. Never includes a key. */
    val apiReason: String? = null,
    /** Whether this APK sent a build-time API key; the key value is never exposed. */
    val apiKeyConfigured: Boolean = false,
    /** Whether the failed request also carried a Google Books OAuth bearer token. */
    val booksOAuthUsed: Boolean = false
) : IOException(message, cause) {
    internal val isQuotaOrRateLimited: Boolean
        get() = status == 429 || (apiReason != null && apiReason in QUOTA_REASONS)

    /** Short, user-facing explanation of why discovery was incomplete. */
    val userFacingNote: String
        get() = when {
            isQuotaOrRateLimited -> rateLimitNote()
            status != null && status in 500..599 -> "Google Books returned a temporary server error."
            status == 401 && booksOAuthUsed ->
                "Google Books rejected the sign-in credentials. Reconnect Google Books and confirm the Books OAuth scope."
            status == 401 ->
                "Google Books rejected public-search credentials. Check this build's API key and project access."
            status == 403 && booksOAuthUsed ->
                "Google Books rejected the request. Personalized recommendations need the Books OAuth scope; a configured API key can also be refused by key restrictions."
            status == 403 ->
                "Google Books rejected public volume search. Check that the Books API is enabled and any configured API key has valid restrictions."
            else -> message ?: "A Google Books search could not be completed."
        }

    private fun rateLimitNote(): String {
        val reason = when (apiReason) {
            "userRateLimitExceeded", "rateLimitExceeded" -> "Google reports a request-rate limit."
            "dailyLimitExceeded", "quotaExceeded" -> "Google reports an API quota limit."
            else -> if (status == 429) "Google Books is rate-limiting requests (HTTP 429)."
                else "Google Books reports an API quota or rate limit."
        }
        val attribution = when {
            apiKeyConfigured -> "This request sent a Books API key; check that project's Books API quota and key restrictions."
            booksOAuthUsed -> "This request used Books sign-in OAuth and sent no Books API key."
            else -> "This request used anonymous public search; this response alone does not confirm the limiting quota scope."
        }
        val flow = if (booksOAuthUsed) {
            "This Books recommendation request used OAuth; public volume searches do not use that bearer token."
        } else {
            "This public search did not use a Books OAuth token."
        }
        val wait = retryAfterMillis?.let { " Retry-After is about ${((it + 999L) / 1000L).coerceAtLeast(1L)} seconds." }.orEmpty()
        return "$reason $attribution $flow A new key is not a guaranteed fix.$wait"
    }

    private companion object {
        val QUOTA_REASONS = setOf("userRateLimitExceeded", "rateLimitExceeded", "dailyLimitExceeded", "quotaExceeded")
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
    waveDelayMillis: Long = 750,
    fetch: suspend (String) -> List<GoogleBook>
): List<GoogleBook> = searchQueryWavesDetailed(queries, waveDelayMillis, fetch).books

internal suspend fun searchQueryWavesDetailed(
    queries: List<String>,
    waveDelayMillis: Long = 750,
    fetch: suspend (String) -> List<GoogleBook>
): QueryWaveResult {
    val results = mutableListOf<List<GoogleBook>>()
    val failures = mutableListOf<Throwable>()
    // Keep requests serial and stop the wave when Google returns a client/quota error. A
    // burst of genre queries after HTTP 429 only spends more of the same exhausted quota.
    for ((index, query) in queries.withIndex()) {
        if (index > 0 && waveDelayMillis > 0) delay(waveDelayMillis)
        try {
            results += fetch(query)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            failures += failure
            val status = (failure as? GoogleBooksException)?.status
            if (status != null && status in 400..499) break
        }
    }
    val primaryFailure = failures.firstOrNull { (it as? GoogleBooksException)?.isQuotaOrRateLimited == true }
        ?: failures.firstOrNull()
    val failureNote = primaryFailure?.let { failure ->
        (failure as? GoogleBooksException)?.userFacingNote ?: "A Google Books search could not be completed."
    }
    if (failures.isNotEmpty() && results.all { it.isEmpty() }) {
        val booksFailure = primaryFailure as? GoogleBooksException
        throw GoogleBooksException(
            message = "Google Books discovery was incomplete; check the reported status and retry after its cooldown.",
            cause = primaryFailure,
            status = booksFailure?.status,
            retryable = booksFailure?.retryable ?: true,
            retryAfterMillis = booksFailure?.retryAfterMillis,
            apiReason = booksFailure?.apiReason,
            apiKeyConfigured = booksFailure?.apiKeyConfigured ?: false,
            booksOAuthUsed = booksFailure?.booksOAuthUsed ?: false
        )
    }
    return QueryWaveResult(
        books = DiscoveryEligibility.interleave(results),
        complete = failures.isEmpty(),
        failedQueries = failures.size,
        failureNote = failureNote
    )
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

/** An optional project key changes quota attribution; it does not guarantee that rate limits disappear. */
internal fun apiKeyParameter(apiKey: String): String =
    if (apiKey.isBlank()) "" else "&key=" + URLEncoder.encode(apiKey, Charsets.UTF_8.name())

/** Extract only Google's stable reason code; never retain or display request URLs or API keys. */
internal fun googleBooksApiErrorReason(body: String): String? = runCatching {
    val error = JSONObject(body).optJSONObject("error") ?: return null
    val first = error.optJSONArray("errors")?.optJSONObject(0)
    first?.optString("reason")?.takeIf { it.isNotBlank() && it != "null" }
        ?: error.optString("status").takeIf { it.isNotBlank() && it != "null" }
}.getOrNull()

/** Parse delta-seconds or an RFC 1123 Retry-After date, bounded to one day for diagnostics. */
internal fun googleBooksRetryAfterMillis(value: String?, nowMillis: Long = System.currentTimeMillis()): Long? {
    val raw = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val maxMillis = 24L * 60L * 60L * 1000L
    val seconds = raw.toLongOrNull()
    if (seconds != null) return if (seconds < 0) null else seconds.coerceAtMost(86_400L) * 1000L
    val retryAt = runCatching {
        ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
    }.getOrNull() ?: return null
    return (retryAt - nowMillis).coerceIn(0L, maxMillis)
}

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
     * Optional Google Books API key. Empty means anonymous public-search requests without
     * project-key attribution; the limiting quota scope cannot be inferred from the client
     * alone. A valid key attributes requests to a project, but cannot override that project's
     * quota, a disabled API, bad restrictions, or request-rate limits. Supply it with
     * -PcrimsonGoogleBooksApiKey=... or CRIMSON_GOOGLE_BOOKS_API_KEY; it is never stored in
     * the repository and its value is never shown in diagnostics.
     */
    private val apiKey: String = defaultGoogleBooksApiKey(),
    /** Transient network/5xx retry budget. A 429 is retried at most once, only with a short Retry-After. */
    private val maxAttempts: Int = 3,
    /**
     * Android key-restriction headers applied to every request (see [androidAttestationHeaders]).
     * Defaults to none for plain-JVM callers; production passes [googleBooksAndroidHeaders].
     */
    private val androidHeaders: () -> Map<String, String> = { emptyMap() },
    /** Injectable only for deterministic host-side request tests. */
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }
) {
    companion object {
        private const val MIN_AUTOMATIC_RETRY_WAIT_MILLIS = 250L
        private const val MAX_AUTOMATIC_429_WAIT_MILLIS = 5_000L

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
        val connection = connectionFactory(url).apply {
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
                val body = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val reason = googleBooksApiErrorReason(body)
                val reasonText = reason?.let { ", reason=$it" }.orEmpty()
                throw GoogleBooksException(
                    message = "Google Books feedback failed (HTTP $status$reasonText).",
                    status = status,
                    retryable = status == 429 || status in 500..599,
                    retryAfterMillis = googleBooksRetryAfterMillis(connection.getHeaderField("Retry-After")),
                    apiReason = reason,
                    apiKeyConfigured = apiKey.isNotBlank(),
                    booksOAuthUsed = true
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: GoogleBooksException) {
            throw failure
        } catch (failure: Exception) {
            throw GoogleBooksException(
                "Could not send Google Books recommendation feedback.",
                failure,
                apiKeyConfigured = apiKey.isNotBlank(),
                booksOAuthUsed = true
            )
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun fetchQuery(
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

    private suspend fun requestVolumes(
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
                val backoff = if (failure.status == 429) {
                    // Never hammer an exhausted quota. Retry once only when Google gave a
                    // short explicit cooldown; otherwise surface the reason to the reader.
                    val serverWait = failure.retryAfterMillis ?: throw failure
                    if (attempt > 1 || serverWait > MAX_AUTOMATIC_429_WAIT_MILLIS) throw failure
                    serverWait.coerceAtLeast(MIN_AUTOMATIC_RETRY_WAIT_MILLIS)
                } else {
                    failure.retryAfterMillis?.coerceAtMost(MAX_AUTOMATIC_429_WAIT_MILLIS)
                        ?: (350L * (1L shl (attempt - 1)) + (attempt * 97L))
                }
                delay(backoff)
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
        val connection = connectionFactory(url).apply {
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
                val reason = googleBooksApiErrorReason(body)
                val retryAfter = googleBooksRetryAfterMillis(connection.getHeaderField("Retry-After"))
                val reasonText = reason?.let { ", reason=$it" }.orEmpty()
                throw GoogleBooksException(
                    "Google Books request failed (HTTP $status$reasonText).",
                    status = status,
                    retryable = status == 429 || status in 500..599,
                    retryAfterMillis = retryAfter,
                    apiReason = reason,
                    apiKeyConfigured = apiKey.isNotBlank(),
                    booksOAuthUsed = bearerToken != null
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
            throw GoogleBooksException(
                "Could not load Google Books results. Check your connection and try again.",
                error,
                retryable = error is IOException,
                apiKeyConfigured = apiKey.isNotBlank(),
                booksOAuthUsed = bearerToken != null
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun https(value: String): String =
        if (value.startsWith("http://")) "https://" + value.removePrefix("http://") else value

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
}
