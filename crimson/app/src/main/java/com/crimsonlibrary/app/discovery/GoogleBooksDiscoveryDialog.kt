package com.crimsonlibrary.app.discovery

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.crimsonlibrary.app.ShelfItem
import com.crimsonlibrary.app.LibraryDao
import com.crimsonlibrary.app.RecommendationDecision
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import coil.compose.AsyncImage
import org.json.JSONArray
import org.json.JSONObject

private const val PREFS = "crimson_google_books_discovery"
private const val KEY_SUBJECTS = "subjects"
private const val KEY_GENRE_IDS = "genre_ids"
private const val KEY_SAVED = "saved_ids"
private const val KEY_DISMISSED = "dismissed_ids"
private const val KEY_OWNED = "owned_ids"
private const val KEY_CACHE = "cached_books"
private const val KEY_CACHE_SUBJECTS = "cached_subjects"
private const val KEY_CACHE_UPDATED_AT = "cached_updated_at"
private const val KEY_PAGE_GENERATION = "page_generation"
private const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L
private const val KEY_SAVED_BOOK_PREFIX = "saved_book_"
private const val KEY_DISMISSED_BOOK_PREFIX = "dismissed_book_"
private const val KEY_OWNED_BOOK_PREFIX = "owned_book_"
private const val CANDIDATE_POOL_LIMIT = 48
private const val VISIBLE_RECOMMENDATIONS = 12

private fun GoogleBook.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("title", title)
    put("authors", JSONArray(authors))
    put("description", description ?: JSONObject.NULL)
    put("categories", JSONArray(categories))
    put("publishedDate", publishedDate ?: JSONObject.NULL)
    put("language", language ?: JSONObject.NULL)
    put("thumbnailUrl", thumbnailUrl ?: JSONObject.NULL)
    put("previewUrl", previewUrl ?: JSONObject.NULL)
    put("infoUrl", infoUrl ?: JSONObject.NULL)
    put("pageCount", pageCount ?: JSONObject.NULL)
    put("isEbook", isEbook)
    put("averageRating", averageRating.toDouble())
    put("ratingsCount", ratingsCount)
    put("isbn", isbn ?: JSONObject.NULL)
    put("canonicalUrl", canonicalUrl ?: JSONObject.NULL)
    put("publicDomain", publicDomain)
    put("recommendationExplanation", recommendationExplanation ?: JSONObject.NULL)
}

private fun JSONObject.nullableString(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf(String::isNotBlank)

private fun parseGoogleBook(json: JSONObject): GoogleBook = GoogleBook(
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

private fun loadStoredBooks(
    prefs: android.content.SharedPreferences,
    ids: Set<String>,
    prefix: String
): List<GoogleBook> = ids.mapNotNull { id ->
    runCatching {
        prefs.getString(prefix + id, null)?.let { parseGoogleBook(JSONObject(it)) }
    }.getOrNull()
}

private fun recommendationWorkKey(book: GoogleBook): String {
    val isbn = book.isbn?.filter { it.isLetterOrDigit() }?.uppercase().orEmpty()
    if (isbn.isNotBlank()) return "isbn:$isbn"
    val title = book.title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    val author = book.authors.firstOrNull().orEmpty().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    return "title-author:$title|$author"
}

@Composable
fun GoogleBooksDiscoveryDialog(
    dao: LibraryDao,
    excludedTitles: List<String>,
    excludedBooks: List<ShelfItem> = emptyList(),
    personalizedAccessToken: String? = null,
    personalizedStatus: String = "Not connected",
    onConnectPersonalized: () -> Unit = {},
    onLibraryStateChanged: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    val appContext = remember { context.applicationContext }
    val client = remember { GoogleBooksClient(androidHeaders = { googleBooksAndroidHeaders(appContext) }) }
    val scope = rememberCoroutineScope()
    fun persistDecision(decision: RecommendationDecision) {
        scope.launch {
            dao.saveRecommendationDecision(decision)
            onLibraryStateChanged()
        }
    }
    val roomDecisions by dao.recommendationDecisions().collectAsState(initial = emptyList())
    var roomDecisionsLoaded by remember { mutableStateOf(false) }

    val storedGenreIds = remember { prefs.getStringSet(KEY_GENRE_IDS, null)?.toSet() }
    var selectedGenreIds by remember { mutableStateOf(storedGenreIds.orEmpty()) }
    var genresChosen by remember { mutableStateOf(!storedGenreIds.isNullOrEmpty()) }
    var editingGenres by remember { mutableStateOf(false) }
    var subjectsText by remember {
        mutableStateOf(
            if (!storedGenreIds.isNullOrEmpty()) GenreCatalog.labels(storedGenreIds).joinToString(", ")
            else prefs.getString(KEY_SUBJECTS, "") ?: ""
        )
    }
    var books by remember { mutableStateOf(emptyList<GoogleBook>()) }
    var candidatePool by remember { mutableStateOf(emptyList<GoogleBook>()) }
    var refreshJob by remember { mutableStateOf<Job?>(null) }
    var refreshVersion by remember { mutableIntStateOf(0) }
    var pageGeneration by remember { mutableIntStateOf(prefs.getInt(KEY_PAGE_GENERATION, -1).coerceAtLeast(-1)) }
    var savedIds by remember { mutableStateOf(prefs.getStringSet(KEY_SAVED, emptySet()).orEmpty()) }
    var dismissedIds by remember { mutableStateOf(prefs.getStringSet(KEY_DISMISSED, emptySet()).orEmpty()) }
    var ownedIds by remember { mutableStateOf(prefs.getStringSet(KEY_OWNED, emptySet()).orEmpty()) }
    var savedBooks by remember { mutableStateOf(loadStoredBooks(prefs, savedIds, KEY_SAVED_BOOK_PREFIX)) }
    var dismissedBooks by remember { mutableStateOf(loadStoredBooks(prefs, dismissedIds, KEY_DISMISSED_BOOK_PREFIX)) }
    var ownedBooks by remember { mutableStateOf(loadStoredBooks(prefs, ownedIds, KEY_OWNED_BOOK_PREFIX)) }
    var wishlist by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var recommendationSource by remember { mutableStateOf("Subject-based discoveries") }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(roomDecisions) {
        if (!roomDecisionsLoaded) {
            if (roomDecisions.isEmpty()) {
                val legacy = buildList {
                    savedBooks.forEach { add(it to "SAVED") }
                    ownedBooks.forEach { add(it to "OWNED") }
                    dismissedBooks.forEach { add(it to "DISMISSED") }
                }.map { (book, decision) ->
                    RecommendationDecision(
                        volumeId = book.id,
                        workKey = recommendationWorkKey(book),
                        title = book.title,
                        author = book.authors.joinToString(),
                        decision = decision,
                        metadataJson = book.toJson().toString()
                    )
                }
                if (legacy.isNotEmpty()) {
                    dao.saveRecommendationDecisions(legacy)
                    onLibraryStateChanged()
                }
            } else {
                val saved = roomDecisions.filter { it.decision == "SAVED" }
                val owned = roomDecisions.filter { it.decision == "OWNED" }
                val dismissed = roomDecisions.filter { it.decision == "DISMISSED" }
                savedIds = saved.map { it.volumeId }.toSet()
                ownedIds = owned.map { it.volumeId }.toSet()
                dismissedIds = dismissed.map { it.volumeId }.toSet()
                fun restore(rows: List<RecommendationDecision>, prefix: String): List<GoogleBook> =
                    rows.map { row ->
                        runCatching {
                            row.metadataJson?.let { parseGoogleBook(JSONObject(it)) }
                                ?: prefs.getString(prefix + row.volumeId, null)?.let { parseGoogleBook(JSONObject(it)) }
                        }.getOrNull() ?: GoogleBook(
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
                            isEbook = false
                        )
                    }
                savedBooks = restore(saved, KEY_SAVED_BOOK_PREFIX)
                ownedBooks = restore(owned, KEY_OWNED_BOOK_PREFIX)
                dismissedBooks = restore(dismissed, KEY_DISMISSED_BOOK_PREFIX)
                prefs.edit()
                    .putStringSet(KEY_SAVED, savedIds)
                    .putStringSet(KEY_OWNED, ownedIds)
                    .putStringSet(KEY_DISMISSED, dismissedIds)
                    .apply()
            }
            roomDecisionsLoaded = true
        } else {
            val saved = roomDecisions.filter { it.decision == "SAVED" }
            val owned = roomDecisions.filter { it.decision == "OWNED" }
            val dismissed = roomDecisions.filter { it.decision == "DISMISSED" }
            if (roomDecisions.isNotEmpty()) {
                savedIds = saved.map { it.volumeId }.toSet()
                ownedIds = owned.map { it.volumeId }.toSet()
                dismissedIds = dismissed.map { it.volumeId }.toSet()
            }
        }
    }

    val subjects = subjectsText.split(",").map(String::trim).filter(String::isNotEmpty).distinct()
    val rankingSubjects = GenreCatalog.matchTerms(selectedGenreIds)
    val libraryIdentity = remember(excludedBooks) {
        excludedBooks.distinctBy { it.id }.map { LibraryWorkIdentity(it.title, it.author, it.isbn) }
    }

    fun persistIds(key: String, values: Set<String>) {
        prefs.edit().putStringSet(key, values.toSet()).apply()
    }

    fun filterPool(source: List<GoogleBook>): List<GoogleBook> =
        RecommendationEngine.filterAndRank(
            candidates = source,
            subjects = rankingSubjects,
            library = libraryIdentity,
            excludedTitles = excludedTitles,
            savedIds = savedIds,
            dismissedIds = dismissedIds,
            limit = CANDIDATE_POOL_LIMIT,
            savedWorks = savedBooks,
            dismissedWorks = dismissedBooks,
            ownedWorks = ownedBooks
        )

    fun refresh(replacePool: Boolean = false) {
        val lastSuccessfulPage = pageGeneration.coerceAtLeast(-1)
        val requestVersion = ++refreshVersion
        refreshJob?.cancel()
        refreshJob = scope.launch {
            loading = true
            error = null
            try {
                val page = recommendationPage(nextRecommendationGeneration(lastSuccessfulPage, replacePool))
                val requestedPage = page.generation
                // Fetch concurrent waves with independent offsets for relevance and newest.
                val personalized = if (personalizedAccessToken != null && requestedPage == 0) {
                    try {
                        client.personalizedRecommendations(personalizedAccessToken, locale = "en_NG")
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                } else emptyList()
                // The selected genres always drive the candidate pool. Google's optional
                // account-personalized feed may enrich it, but cannot replace the user's choices.
                if (requestVersion != refreshVersion) return@launch

                if (personalized.isNotEmpty()) {
                    recommendationSource = "Your genres + Google Books personalized recommendations"
                } else {
                    recommendationSource = "Your selected genres"
                }
                val avoidVisible = if (requestedPage > 0) books.map { it.id }.toSet() else emptySet()
                val initialCandidates = if (replacePool) personalized else candidatePool + personalized
                val pageLoad = loadRecommendationPages(
                    lastSuccessfulGeneration = lastSuccessfulPage,
                    replacePool = replacePool,
                    seed = initialCandidates,
                    targetCount = VISIBLE_RECOMMENDATIONS,
                    maxPages = 6,
                    fetchPage = { requested ->
                        client.searchQueryPage(
                            GenreCatalog.queries(selectedGenreIds),
                            maxResultsPerQuery = 20,
                            startIndex = requested.startIndex,
                            orderBy = requested.orderBy
                        )
                    },
                    rank = { source ->
                        RecommendationEngine.filterAndRank(
                            candidates = source,
                            subjects = rankingSubjects,
                            library = libraryIdentity,
                            excludedTitles = excludedTitles,
                            savedIds = savedIds,
                            dismissedIds = dismissedIds,
                            avoidIds = avoidVisible,
                            limit = CANDIDATE_POOL_LIMIT,
                            savedWorks = savedBooks,
                            dismissedWorks = dismissedBooks,
                            ownedWorks = ownedBooks
                        )
                    }
                )
                if (requestVersion != refreshVersion) return@launch
                // Keep previously cached discoveries when an offline/partial replacement
                // fails. Never mark incomplete replacement results as a fresh complete cache.
                val ranked = if (pageLoad.incomplete) filterPool(pageLoad.books + candidatePool) else pageLoad.books
                candidatePool = ranked
                books = ranked.take(VISIBLE_RECOMMENDATIONS)
                pageGeneration = if (pageLoad.incomplete) (if (replacePool) -1 else lastSuccessfulPage) else pageLoad.lastSuccessfulGeneration
                val cacheEdit = prefs.edit().putInt(KEY_PAGE_GENERATION, pageGeneration)
                if (!pageLoad.incomplete) {
                    cacheEdit.putString(KEY_CACHE, JSONArray(ranked.map { it.toJson() }).toString())
                        .putString(KEY_CACHE_SUBJECTS, subjects.joinToString("|"))
                        .putLong(KEY_CACHE_UPDATED_AT, if (pageLoad.incomplete) 0L else System.currentTimeMillis())
                }
                cacheEdit.apply()

                error = when {
                    pageLoad.incomplete ->
                        (pageLoad.failureNote ?: "Some Google Books searches failed.") +
                            " Showing the discoveries that loaded; retry to fetch the rest."
                    books.size < VISIBLE_RECOMMENDATIONS && pageLoad.exhausted ->
                        "Only " + books.size + " eligible results are available. You've reached the end of the available results."
                    books.size < VISIBLE_RECOMMENDATIONS ->
                        "Showing " + books.size + " eligible results. More discoveries can be loaded."
                    else -> null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (requestVersion != refreshVersion) return@launch
                val cached = runCatching {
                    val array = JSONArray(prefs.getString(KEY_CACHE, "[]"))
                    (0 until array.length()).mapNotNull { index ->
                        array.optJSONObject(index)?.let { parseGoogleBook(it) }
                    }
                }.getOrDefault(emptyList())
                val cachedSubjects = prefs.getString(KEY_CACHE_SUBJECTS, "")
                    .orEmpty().split("|").filter(String::isNotBlank)
                val fallback = if (cachedSubjects == subjects) filterPool(cached) else emptyList()
                candidatePool = fallback
                books = fallback.take(VISIBLE_RECOMMENDATIONS)
                error = if (books.isNotEmpty()) {
                    "You're offline or Google Books is unavailable. Showing cached discoveries."
                } else {
                    "Couldn't load recommendations. Check your connection and try again."
                }
            } finally {
                if (requestVersion == refreshVersion) {
                    loading = false
                    loaded = true
                }
            }
        }
    }

    fun removeFromDiscover(book: GoogleBook, save: Boolean, owned: Boolean = false) {
        val rating = when {
            save -> {
                savedIds = savedIds + book.id
                savedBooks = savedBooks.filterNot { it.id == book.id } + book
                persistIds(KEY_SAVED, savedIds)
                prefs.edit().putString(KEY_SAVED_BOOK_PREFIX + book.id, book.toJson().toString()).apply()
                persistDecision(RecommendationDecision(book.id, recommendationWorkKey(book), book.title, book.authors.joinToString(), "SAVED", metadataJson = book.toJson().toString()))
                null // Wishlist is not the same as ownership, so do not send HAVE_IT.
            }
            owned -> {
                ownedIds = ownedIds + book.id
                ownedBooks = ownedBooks.filterNot { it.id == book.id } + book
                persistIds(KEY_OWNED, ownedIds)
                prefs.edit().putString(KEY_OWNED_BOOK_PREFIX + book.id, book.toJson().toString()).apply()
                persistDecision(RecommendationDecision(book.id, recommendationWorkKey(book), book.title, book.authors.joinToString(), "OWNED", metadataJson = book.toJson().toString()))
                "HAVE_IT"
            }
            else -> {
                dismissedIds = dismissedIds + book.id
                dismissedBooks = dismissedBooks.filterNot { it.id == book.id } + book
                persistIds(KEY_DISMISSED, dismissedIds)
                prefs.edit().putString(KEY_DISMISSED_BOOK_PREFIX + book.id, book.toJson().toString()).apply()
                persistDecision(RecommendationDecision(book.id, recommendationWorkKey(book), book.title, book.authors.joinToString(), "DISMISSED", metadataJson = book.toJson().toString()))
                "NOT_INTERESTED"
            }
        }
        if (rating != null) personalizedAccessToken?.let { token ->
            scope.launch {
                try {
                    client.rateRecommendation(token, book.id, rating, locale = "en_NG")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Local ownership/exclusion state remains authoritative when Google is offline.
                }
            }
        }
        candidatePool = filterPool(candidatePool)
        books = candidatePool.take(VISIBLE_RECOMMENDATIONS)
        if (books.size < VISIBLE_RECOMMENDATIONS) refresh()
    }

    // Re-filter when Room finishes loading or the catalogue changes while this dialog is open.
    LaunchedEffect(libraryIdentity, excludedTitles, loaded) {
        if (loaded && candidatePool.isNotEmpty()) {
            val previousPool = candidatePool
            candidatePool = filterPool(previousPool)
            books = candidatePool.take(VISIBLE_RECOMMENDATIONS)
            if (previousPool.isNotEmpty() && books.size < VISIBLE_RECOMMENDATIONS && !loading) refresh()
        }
    }

    LaunchedEffect(subjectsText, genresChosen) {
        if (genresChosen) {
        val cached = runCatching {
            val array = JSONArray(prefs.getString(KEY_CACHE, "[]"))
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { parseGoogleBook(it) }
            }
        }.getOrDefault(emptyList())
        val cachedSubjects = prefs.getString(KEY_CACHE_SUBJECTS, "")
            .orEmpty().split("|").filter(String::isNotBlank)
        val usableCache = if (cachedSubjects == subjects) filterPool(cached) else emptyList()
        if (cachedSubjects.isNotEmpty() && cachedSubjects != subjects) {
            pageGeneration = -1
            prefs.edit().putInt(KEY_PAGE_GENERATION, -1).apply()
        }
        candidatePool = usableCache
        books = usableCache.take(VISIBLE_RECOMMENDATIONS)

        val cacheAge = System.currentTimeMillis() - prefs.getLong(KEY_CACHE_UPDATED_AT, 0L)
        if (usableCache.isNotEmpty() && cacheAge >= 0L && cacheAge < CACHE_TTL_MS) {
            loaded = true
        } else {
            refresh()
        }
        }
    }

    Dialog(onDismissRequest = { if (genresChosen) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxWidth(0.97f).fillMaxHeight(0.94f).testTag("reading-nook-dialog"),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.background
        ) {
            if (!genresChosen || editingGenres) {
                GenreOnboardingScreen(
                    initialSelected = selectedGenreIds,
                    onContinue = { chosen ->
                        selectedGenreIds = chosen
                        genresChosen = true
                        editingGenres = false
                        subjectsText = GenreCatalog.labels(chosen).joinToString(", ")
                        prefs.edit()
                            .putStringSet(KEY_GENRE_IDS, chosen)
                            .putString(KEY_SUBJECTS, subjectsText)
                            .putInt(KEY_PAGE_GENERATION, -1)
                            .apply()
                        onLibraryStateChanged()
                        candidatePool = emptyList()
                        books = emptyList()
                        pageGeneration = -1
                    },
                    onCancel = if (genresChosen) ({ editingGenres = false }) else null
                )
            } else Column(Modifier.fillMaxSize().padding(18.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Reading Nook", style = MaterialTheme.typography.headlineSmall)
                        Text("Discover your next read", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !wishlist, onClick = { wishlist = false }, label = { Text("Discover") })
                    FilterChip(selected = wishlist, onClick = { wishlist = true }, label = { Text("Wishlist (" + savedIds.size + ")") })
                }
                if (!wishlist) {
                    Text(recommendationSource, style = MaterialTheme.typography.labelSmall)
                    if (personalizedAccessToken == null) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(personalizedStatus, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).padding(end = 8.dp).testTag("reading-nook-connection-status"))
                            TextButton(onClick = onConnectPersonalized, modifier = Modifier.testTag("connect-google-books")) {
                                Text("Connect Google Books")
                            }
                        }
                    } else {
                        Text("Personalized feed connected for this session", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!wishlist) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("Your genres", style = MaterialTheme.typography.labelLarge)
                            Text(subjectsText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { editingGenres = true }) { Text("Edit genres") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { refresh() }, enabled = !loading && subjects.isNotEmpty()) {
                            Text(if (error != null) "Load more / retry" else "Load more")
                        }
                        TextButton(
                            onClick = {
                                // Keep the current shelf visible until its replacement succeeds.
                                refresh(replacePool = true)
                            },
                            enabled = !loading && subjects.isNotEmpty()
                        ) { Text("Refresh recommendations") }
                    }
                }
                if (loading && books.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }

                val visible = if (wishlist) savedBooks else books
                if (wishlist && visible.isEmpty()) {
                    Text(
                        "Your wishlist is empty. Save books from Discover to keep them here.",
                        modifier = Modifier.padding(18.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        items(visible, key = { it.id }) { book ->
                            ElevatedCard(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp)) {
                                    book.thumbnailUrl?.let { cover ->
                                        AsyncImage(
                                            model = cover,
                                            contentDescription = "Cover of " + book.title,
                                            modifier = Modifier.fillMaxWidth().height(150.dp),
                                            contentScale = ContentScale.Fit
                                        )
                                    }
                                    Text(book.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        book.authors.joinToString().ifBlank { "Author not listed" },
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    book.categories.firstOrNull()?.let {
                                        Text(it, style = MaterialTheme.typography.labelSmall)
                                    }
                                    book.recommendationExplanation?.takeIf(String::isNotBlank)?.let {
                                        Text("Why this was recommended: " + it, style = MaterialTheme.typography.bodySmall)
                                    }
                                    book.description?.take(360)?.let {
                                        Text(
                                            it,
                                            maxLines = 4,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(top = 8.dp)
                                        )
                                    }
                                    if (book.averageRating > 0f && book.ratingsCount > 0) {
                                        Text(
                                            "Rating: " + "%.1f".format(book.averageRating) + " · " + book.ratingsCount + " ratings",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    Text(
                                        when {
                                            book.previewUrl != null -> "Google Books preview available"
                                            book.infoUrl != null -> "Google Books details available"
                                            else -> "Metadata only"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        if (book.previewUrl != null || book.infoUrl != null) {
                                            TextButton(onClick = {
                                                val target = book.previewUrl ?: book.infoUrl
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                                                }
                                            }) { Text("Preview") }
                                        }
                                        if (wishlist) {
                                            TextButton(onClick = {
                                                savedIds = savedIds - book.id
                                                savedBooks = savedBooks.filterNot { it.id == book.id }
                                                persistIds(KEY_SAVED, savedIds)
                                                prefs.edit().remove(KEY_SAVED_BOOK_PREFIX + book.id).apply()
                                                persistDecision(RecommendationDecision(
                                                    volumeId = book.id,
                                                    workKey = recommendationWorkKey(book),
                                                    title = book.title,
                                                    author = book.authors.joinToString(),
                                                    decision = "REMOVED",
                                                    metadataJson = book.toJson().toString()
                                                ))
                                            }) { Text("Remove") }
                                        } else {
                                            TextButton(onClick = { removeFromDiscover(book, save = true) }) { Text("Save") }
                                            TextButton(onClick = { removeFromDiscover(book, save = false, owned = true) }) { Text("I own this") }
                                            TextButton(onClick = { removeFromDiscover(book, save = false) }) { Text("Not interested") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
