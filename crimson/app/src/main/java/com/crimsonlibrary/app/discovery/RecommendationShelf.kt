package com.crimsonlibrary.app.discovery

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.crimsonlibrary.app.CrimsonPalette
import com.crimsonlibrary.app.LibraryDao
import com.crimsonlibrary.app.RecommendationDecision
import com.crimsonlibrary.app.SafeExternalLink
import com.crimsonlibrary.app.ShelfItem
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

private const val PREFS = "crimson_google_books_discovery"
private const val KEY_GENRE_IDS = "genre_ids"
private const val KEY_SHELF_CACHE = "shelf_cache_books"
private const val KEY_SHELF_CACHE_AT = "shelf_cache_updated_at"
private const val SHELF_CACHE_TTL_MS = 24L * 60L * 60L * 1000L

/** Cards shown in the home "Recommended for you" row; the Reading Nook keeps the full 12+ pool. */
private const val SHELF_CARDS = 10

/** Used only when the reader has not picked genres yet, so the home shelf is never empty by design. */
private val DEFAULT_SHELF_QUERIES = listOf(
    "subject:Fiction", "subject:Fantasy", "subject:\"Science Fiction\"",
    "subject:Mystery", "subject:Romance", "subject:Thriller"
)

private fun shelfBookToJson(book: GoogleBook): JSONObject = JSONObject().apply {
    put("id", book.id)
    put("title", book.title)
    put("authors", JSONArray(book.authors))
    put("description", book.description ?: JSONObject.NULL)
    put("categories", JSONArray(book.categories))
    put("publishedDate", book.publishedDate ?: JSONObject.NULL)
    put("language", book.language ?: JSONObject.NULL)
    put("thumbnailUrl", book.thumbnailUrl ?: JSONObject.NULL)
    put("previewUrl", book.previewUrl ?: JSONObject.NULL)
    put("infoUrl", book.infoUrl ?: JSONObject.NULL)
    put("pageCount", book.pageCount ?: JSONObject.NULL)
    put("isEbook", book.isEbook)
    put("averageRating", book.averageRating.toDouble())
    put("ratingsCount", book.ratingsCount)
    put("isbn", book.isbn ?: JSONObject.NULL)
    put("canonicalUrl", book.canonicalUrl ?: JSONObject.NULL)
    put("publicDomain", book.publicDomain)
    put("recommendationExplanation", book.recommendationExplanation ?: JSONObject.NULL)
}

private fun JSONObject.nullableString(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf(String::isNotBlank)

private fun parseShelfBook(json: JSONObject): GoogleBook = GoogleBook(
    id = json.optString("id"),
    title = json.optString("title"),
    authors = json.optJSONArray("authors")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
    description = json.nullableString("description"),
    categories = json.optJSONArray("categories")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
    publishedDate = json.nullableString("publishedDate"),
    language = json.nullableString("language"),
    thumbnailUrl = json.nullableString("thumbnailUrl"),
    previewUrl = json.nullableString("previewUrl"),
    infoUrl = json.nullableString("infoUrl"),
    pageCount = if (json.isNull("pageCount")) null else json.optInt("pageCount"),
    isEbook = json.optBoolean("isEbook"),
    averageRating = json.optDouble("averageRating", 0.0).toFloat(),
    ratingsCount = json.optInt("ratingsCount", 0),
    isbn = json.nullableString("isbn"),
    canonicalUrl = json.nullableString("canonicalUrl"),
    publicDomain = json.optBoolean("publicDomain"),
    recommendationExplanation = json.nullableString("recommendationExplanation")
)

private fun loadShelfCache(prefs: android.content.SharedPreferences): List<GoogleBook> =
    runCatching {
        val raw = prefs.getString(KEY_SHELF_CACHE, null) ?: return emptyList()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i -> runCatching { parseShelfBook(arr.optJSONObject(i)) }.getOrNull() }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
    }.getOrDefault(emptyList())

private fun saveShelfCache(prefs: android.content.SharedPreferences, books: List<GoogleBook>) {
    prefs.edit()
        .putString(KEY_SHELF_CACHE, JSONArray(books.map { shelfBookToJson(it) }).toString())
        .putLong(KEY_SHELF_CACHE_AT, System.currentTimeMillis())
        .apply()
}

private fun cacheIsStale(prefs: android.content.SharedPreferences): Boolean =
    System.currentTimeMillis() - prefs.getLong(KEY_SHELF_CACHE_AT, 0L) > SHELF_CACHE_TTL_MS

/** Rebuilds just enough of a GoogleBook from a stored decision to exclude its work from the shelf. */
private fun decisionBook(row: RecommendationDecision): GoogleBook = GoogleBook(
    id = row.volumeId,
    title = row.title,
    authors = row.author.split(",").map(String::trim).filter(String::isNotBlank),
    description = null,
    categories = emptyList(),
    publishedDate = null,
    language = null,
    thumbnailUrl = null,
    previewUrl = null,
    infoUrl = null,
    pageCount = null,
    isEbook = false,
    isbn = if (row.workKey.startsWith("isbn:")) row.workKey.removePrefix("isbn:") else null
)

/**
 * The home-screen "Recommended for you" row from the Reading Room design: a horizontally
 * scrollable shelf of Google Books cards under the reading shelf, labelled with the Google Recs
 * badge. It is cache-first and never blocks or replaces the private library: a failed or offline
 * refresh keeps the last good cards (or a one-line note) while the shelf below stays fully usable.
 * Cards only open Google Books preview/info links — a preview link is never a download entitlement,
 * and nothing from the private library is uploaded to produce these cards.
 */
@Composable
fun RecommendationShelf(
    dao: LibraryDao,
    libraryBooks: List<ShelfItem>,
    excludedTitles: List<String>,
    personalizedAccessToken: String?,
    onOpenReadingNook: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appContext = remember { context.applicationContext }
    val prefs = remember { appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    val client = remember { GoogleBooksClient(androidHeaders = { googleBooksAndroidHeaders(appContext) }) }
    val decisions by dao.recommendationDecisions().collectAsState(initial = emptyList())

    val genreIds = remember { prefs.getStringSet(KEY_GENRE_IDS, null).orEmpty() }
    val genreKey = genreIds.sorted().joinToString("|")
    val subjects = remember(genreKey) { GenreCatalog.matchTerms(genreIds) }
    val queries = remember(genreKey) { GenreCatalog.queries(genreIds).ifEmpty { DEFAULT_SHELF_QUERIES } }
    val libraryIdentity = remember(libraryBooks) {
        libraryBooks.distinctBy { it.id }.map { LibraryWorkIdentity(it.title, it.author, it.isbn) }
    }

    var cards by remember { mutableStateOf(loadShelfCache(prefs)) }
    var loading by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var source by remember { mutableStateOf("Based on your reading") }
    var retryGeneration by remember { mutableStateOf(0) }

    LaunchedEffect(genreKey, personalizedAccessToken != null, retryGeneration) {
        // Cache-first: the offline shelf keeps working and a failed refresh never empties it.
        // Keep any partial cards already on screen when Retry starts; they are deliberately
        // not written to the completed-result cache, but should not disappear on a failed retry.
        val previouslyShown = cards
        val cached = loadShelfCache(prefs)
        cards = (previouslyShown + cached).distinctBy { it.id }.take(SHELF_CARDS)
        if (cards.isNotEmpty() && !cacheIsStale(prefs) && retryGeneration == 0) return@LaunchedEffect
        loading = true
        note = null
        try {
            var personalizedFailure: Exception? = null
            val personalized = if (personalizedAccessToken != null) {
                try {
                    client.personalizedRecommendations(personalizedAccessToken, locale = "en_NG")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    personalizedFailure = failure
                    emptyList()
                }
            } else emptyList()

            var queryFailure: Exception? = null
            val queryPage = try {
                client.searchQueryPage(queries, maxResultsPerQuery = 20)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                queryFailure = failure
                QueryWaveResult(
                    books = emptyList(),
                    complete = false,
                    failedQueries = 1,
                    failureNote = (failure as? GoogleBooksException)?.userFacingNote
                        ?: "A Google Books search could not be completed."
                )
            }
            val complete = queryFailure == null && queryPage.complete
            val previousCards = if (complete) emptyList() else cards
            val ranked = RecommendationEngine.filterAndRank(
                candidates = personalized + queryPage.books + previousCards,
                subjects = subjects.ifEmpty { listOf("Fiction") },
                library = libraryIdentity,
                excludedTitles = excludedTitles,
                savedIds = decisions.filter { it.decision == "SAVED" }.map { it.volumeId }.toSet(),
                dismissedIds = decisions.filter { it.decision == "DISMISSED" }.map { it.volumeId }.toSet(),
                limit = SHELF_CARDS,
                savedWorks = decisions.filter { it.decision == "SAVED" }.map(::decisionBook),
                dismissedWorks = decisions.filter { it.decision == "DISMISSED" }.map(::decisionBook),
                ownedWorks = decisions.filter { it.decision == "OWNED" }.map(::decisionBook)
            )
            source = if (personalized.isNotEmpty()) "Your genres + Google Books personalized recommendations" else "Based on your reading"
            if (complete) {
                cards = ranked
                saveShelfCache(prefs, ranked)
                note = if (ranked.isEmpty()) {
                    (personalizedFailure as? GoogleBooksException)?.userFacingNote
                        ?: "No new discoveries right now — try again later."
                } else null
            } else {
                // Show partial results and keep stale, previously good cards. Never publish
                // an incomplete wave as a fresh 24-hour cache.
                if (ranked.isNotEmpty()) cards = ranked
                note = queryPage.failureNote
                    ?: (queryFailure as? GoogleBooksException)?.userFacingNote
                    ?: (personalizedFailure as? GoogleBooksException)?.userFacingNote
                    ?: "Some Google Books searches failed. Retry to continue discovery."
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            note = (failure as? GoogleBooksException)?.userFacingNote
                ?: "Recommendations need an internet connection. Your library works offline."
        } finally {
            loading = false
        }
    }

    val rose = Color(CrimsonPalette.ROSE)
    val ink = Color(CrimsonPalette.ON_SURFACE)
    val muted = Color(CrimsonPalette.ON_SURFACE_MUTED)

    Column(modifier = modifier.testTag("recommendation-shelf")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("RECOMMENDED FOR YOU", style = MaterialTheme.typography.labelSmall,
                color = rose, letterSpacing = 1.5.sp, modifier = Modifier.testTag("recommendation-shelf-title"))
            Spacer(Modifier.width(8.dp))
            Surface(shape = RoundedCornerShape(999.dp), color = Color(CrimsonPalette.PRIMARY_CONTAINER)) {
                Text("G Google Recs", style = MaterialTheme.typography.labelSmall,
                    color = Color(CrimsonPalette.ON_PRIMARY_CONTAINER),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onOpenReadingNook, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("recommendation-view-all")) {
                Text("View all →", style = MaterialTheme.typography.labelLarge, color = Color(CrimsonPalette.ROSE_STRONG))
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            cards.isNotEmpty() -> Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                cards.forEach { book -> RecommendationCard(book) }
            }
            loading -> Text("Finding stories for you…", style = MaterialTheme.typography.bodySmall,
                color = muted, modifier = Modifier.testTag("recommendation-loading"))
            else -> Text(note ?: "Recommendations appear here when Google Books is reachable.",
                style = MaterialTheme.typography.bodySmall, color = muted,
                modifier = Modifier.testTag("recommendation-empty"))
        }
        note?.takeIf { !loading }?.let { currentNote ->
            if (cards.isNotEmpty()) Text(currentNote, style = MaterialTheme.typography.bodySmall, color = muted)
            TextButton(onClick = { retryGeneration += 1 }, modifier = Modifier.testTag("recommendation-retry")) {
                Text("Retry")
            }
        }
        if (cards.isNotEmpty()) {
            Text(source, style = MaterialTheme.typography.labelSmall, color = muted.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RecommendationCard(book: GoogleBook) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .width(104.dp)
            .testTag("recommendation-card-" + book.id)
            .clickable {
                val target = book.previewUrl ?: book.infoUrl
                if (target != null && SafeExternalLink.isAllowed(target)) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                }
            },
        shape = RoundedCornerShape(12.dp),
        color = Color(CrimsonPalette.SURFACE_HIGH),
        border = BorderStroke(1.dp, Color(CrimsonPalette.OUTLINE_SOFT))
    ) {
        Column(Modifier.padding(6.dp)) {
            Box(
                Modifier.fillMaxWidth().height(132.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF3A2230)),
                contentAlignment = Alignment.Center
            ) {
                val cover = book.thumbnailUrl?.takeIf { it.startsWith("http") }?.let { if (it.startsWith("http://")) "https://" + it.removePrefix("http://") else it }
                if (cover != null) {
                    AsyncImage(model = cover, contentDescription = "Cover of " + book.title,
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Text("✿", color = Color(CrimsonPalette.ROSE), style = MaterialTheme.typography.headlineMedium)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(book.title, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Serif,
                color = Color(CrimsonPalette.ON_SURFACE), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(book.authors.joinToString(", "), style = MaterialTheme.typography.labelSmall,
                color = Color(CrimsonPalette.ON_SURFACE_MUTED), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val rating = if (book.ratingsCount > 0 && book.averageRating > 0f) {
                "★ %.1f (%d)".format(book.averageRating, book.ratingsCount)
            } else {
                book.categories.firstOrNull().orEmpty()
            }
            if (rating.isNotBlank()) {
                Text(rating, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
