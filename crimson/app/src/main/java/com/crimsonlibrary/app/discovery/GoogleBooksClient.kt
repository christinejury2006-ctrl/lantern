package com.crimsonlibrary.app.discovery

import kotlinx.coroutines.Dispatchers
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
    val isEbook: Boolean
)

class GoogleBooksException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Public metadata discovery. It does not require Drive authorization or upload private reading data. */
class GoogleBooksClient(
    private val connectTimeoutMillis: Int = 8_000,
    private val readTimeoutMillis: Int = 12_000
) {
    suspend fun searchSubjects(
        subjects: List<String>,
        maxResultsPerSubject: Int = 20,
        language: String = "en"
    ): List<GoogleBook> = withContext(Dispatchers.IO) {
        val cleanSubjects = subjects.map(String::trim).filter(String::isNotEmpty).distinct()
        if (cleanSubjects.isEmpty()) return@withContext emptyList()
        require(maxResultsPerSubject in 1..40) { "maxResultsPerSubject must be between 1 and 40" }

        // Keep relevance order within each subject, but rotate between subjects. Without this,
        // the first subject can fill all 12 visible cards before later preferences are considered.
        val resultsBySubject = cleanSubjects.map { subject ->
            fetchSubject(subject, maxResultsPerSubject, language)
        }
        DiscoveryEligibility.interleave(resultsBySubject)
    }

    suspend fun search(query: String, maxResults: Int = 20, language: String = "en"): List<GoogleBook> =
        withContext(Dispatchers.IO) {
            val cleanQuery = query.trim()
            if (cleanQuery.isEmpty()) return@withContext emptyList()
            require(maxResults in 1..40) { "maxResults must be between 1 and 40" }
            requestVolumes("q=" + encode(cleanQuery), maxResults, language)
        }

    private fun fetchSubject(subject: String, maxResults: Int, language: String): List<GoogleBook> =
        requestVolumes("q=" + encode("subject:\\"$subject\\""), maxResults, language)

    private fun requestVolumes(query: String, maxResults: Int, language: String): List<GoogleBook> {
        val url = URL(
            "https://www.googleapis.com/books/v1/volumes?" + query +
                "&maxResults=" + maxResults + "&orderBy=relevance&printType=books&langRestrict=" + encode(language)
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "CrimsonLibrary/1.0")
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
                    val imageLinks = volume.optJSONObject("imageLinks")
                    add(GoogleBook(
                        id = id,
                        title = title,
                        authors = authors,
                        description = volume.optString("description").takeIf(String::isNotBlank),
                        categories = categories,
                        publishedDate = volume.optString("publishedDate").takeIf(String::isNotBlank),
                        language = volume.optString("language").takeIf(String::isNotBlank),
                        thumbnailUrl = imageLinks?.optString("thumbnail")?.takeIf(String::isNotBlank),
                        previewUrl = volume.optString("previewLink").takeIf(String::isNotBlank),
                        infoUrl = volume.optString("infoLink").takeIf(String::isNotBlank),
                        pageCount = volume.optInt("pageCount").takeIf { it > 0 },
                        isEbook = item.optJSONObject("saleInfo")?.optString("isEbook") == "true"
                    ))
                }
            }
        } catch (error: GoogleBooksException) {
            throw error
        } catch (error: Exception) {
            throw GoogleBooksException("Could not load Google Books results. Check your connection and try again.", error)
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
}
