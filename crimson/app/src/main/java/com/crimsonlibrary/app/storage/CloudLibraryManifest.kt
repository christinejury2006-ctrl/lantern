package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex
import com.crimsonlibrary.app.audiocloud.AudioCloudBundle
import com.crimsonlibrary.app.audiocloud.AudioCloudSnapshotCodec
import org.json.JSONArray
import org.json.JSONObject

/**
 * Portable, versioned catalogue record stored beside a verified Drive original.
 * The manifest contains metadata and state only; book/cover payloads remain separate objects.
 */
data class CloudLibraryManifest(
    val schemaVersion: Int = DEFAULT_VERSION,
    val bookId: String,
    val originalObjectKey: String,
    val originalSha256: String,
    val originalSizeBytes: Long,
    val displayName: String,
    val mimeType: String,
    val format: String,
    val title: String,
    val author: String,
    val description: String = "",
    val language: String? = null,
    val identifiers: Map<String, String> = emptyMap(),
    val isbn: String? = null,
    val asin: String? = null,
    val publisher: String? = null,
    val publicationDate: String? = null,
    val coverObjectKey: String? = null,
    val coverSha256: String? = null,
    val series: String = "",
    val seriesNumber: Int? = null,
    val collections: List<ManifestCollection> = emptyList(),
    val bookmarks: List<ManifestBookmark> = emptyList(),
    val annotations: List<ManifestAnnotation> = emptyList(),
    val readingProgress: ManifestReadingProgress? = null,
    val listeningProgress: List<ManifestListeningProgress> = emptyList(),
    val libraryState: ManifestLibraryState? = null,
    val audioBundleSnapshot: String? = null,
    val workId: String? = null,
    val updatedAtEpochMillis: Long
) {
    init {
        require(schemaVersion in 1..CURRENT_VERSION) { "Unsupported Crimson manifest version: $schemaVersion" }
        require(bookId.isNotBlank() && originalObjectKey.isNotBlank())
        require(originalSha256.matches(Regex("(?i)^[a-f0-9]{64}$"))) { "A SHA-256 checksum is required." }
        require(originalSizeBytes > 0L)
        require(displayName.isNotBlank() && format.isNotBlank() && title.isNotBlank())
        require((coverObjectKey == null) == (coverSha256 == null)) {
            "A cover object key and checksum must be supplied together."
        }
        require(coverObjectKey == null || coverObjectKey.startsWith("cover:"))
        require(coverSha256 == null || coverSha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
        require(seriesNumber == null || seriesNumber > 0)
        require(workId == null || (schemaVersion >= EDITIONS_VERSION && workId.matches(Regex("(?i)^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")))) {
            "Invalid edition work identity."
        }
        libraryState?.let {
            require(it.state in setOf("ACTIVE", "ARCHIVED", "TRASHED")) { "Invalid library state." }
            require(it.importedAtEpochMillis >= 0 && (it.archivedAtEpochMillis == null || it.archivedAtEpochMillis >= 0) &&
                (it.trashedAtEpochMillis == null || it.trashedAtEpochMillis >= 0)) { "Invalid library state timestamp." }
        }
        require(listeningProgress.all { it.trackIndex >= 0 }) { "Listening track indices cannot be negative." }
        if (format.equals("AUDIO", ignoreCase = true)) {
            require(listeningProgress.size <= 1 && listeningProgress.all { state ->
                state.fileKey.isNotBlank() && state.fileKey.length <= 128 && state.trackIndex == 0 &&
                    state.positionMs >= 0 && state.durationMs >= 0 && state.speed.isFinite() &&
                    state.speed in 0.5f..3f && state.lastPlayedEpochMillis >= 0 && state.revision >= 0
            }) { "Invalid single-file audiobook listening state." }
        }
        if (format.equals("AUDIO_BUNDLE", ignoreCase = true)) {
            require(schemaVersion >= BUNDLE_VERSION) { "Grouped audiobooks require a version 4 manifest." }
            val bundle = requireNotNull(bundleMapping()) { "Grouped audiobook track mapping is required." }
            require(listeningProgress.size <= 1 && listeningProgress.all { state ->
                state.fileKey.isNotBlank() && state.fileKey.length <= 128 && state.trackIndex in bundle.tracks.indices &&
                    state.positionMs >= 0 && state.durationMs >= 0 && state.speed.isFinite() &&
                    state.speed in 0.5f..3f && state.lastPlayedEpochMillis >= 0 && state.revision >= 0
            }) { "Invalid grouped audiobook listening state." }
        } else require(audioBundleSnapshot == null) { "Track mappings are only valid for grouped audiobooks." }
        require(annotations.size <= MAX_ANNOTATIONS) { "The manifest contains too many EPUB annotations." }
        require(annotations.map { it.id }.distinct().size == annotations.size) { "Annotation IDs must be unique within a manifest." }
        annotations.forEach { annotation ->
            require(annotation.id.isNotBlank() && annotation.id.length <= 128)
            require(annotation.locatorJson.isNotBlank() && annotation.locatorJson.length <= MAX_LOCATOR_CHARS)
            require(annotation.quote.isNotBlank() && annotation.quote.length <= MAX_QUOTE_CHARS)
            require(annotation.anchorVersion > 0)
        }
    }

    /** Track identities are tied to this manifest's book and original, not a transferable path. */
    internal fun bundleMapping(): AudioCloudBundle? {
        val raw = audioBundleSnapshot ?: return null
        val snapshot = AudioCloudSnapshotCodec.decode(raw)
        require(snapshot.queue == null && snapshot.bundles.size == 1) { "Invalid grouped audiobook mapping." }
        val bundle = snapshot.bundles.single()
        require(bundle.bookId == bookId && bundle.originalObjectKey == originalObjectKey &&
            bundle.archiveSha256.equals(originalSha256, ignoreCase = true) && bundle.archiveSizeBytes == originalSizeBytes &&
            (schemaVersion >= BUNDLE_PROGRESS_VERSION || bundle.progress.isEmpty()) &&
            bundle.progress.all { it.speed in 0.5..3.0 }) { "Audiobook mapping does not match the original." }
        return bundle
    }

    /** Verify the actual downloaded archive against the mapping before enabling playback. */
    internal fun validateBundleArchive(index: AudioBundleArchiveIndex.Index) {
        val bundle = requireNotNull(bundleMapping()) { "Grouped audiobook track mapping is required." }
        AudioCloudSnapshotCodec.validateArchiveMapping(bundle, index)
    }

    /** Rejects cross-book, stale-size and unsupported-format manifest pairings. */
    fun validateFor(remote: RemoteObject): CloudLibraryManifest {
        require(remote.objectType == "original") { "A catalogue manifest can only describe an original book object." }
        require(bookId == remote.objectKey && originalObjectKey == remote.objectKey) {
            "The catalogue manifest belongs to a different book."
        }
        require(originalSizeBytes == remote.sizeBytes) {
            "The catalogue manifest size does not match the remote original."
        }
        require(remote.sha256?.let { originalSha256.equals(it, ignoreCase = true) } == true) {
            "The catalogue manifest checksum does not match the remote original."
        }
        require(format.uppercase() in SUPPORTED_FORMATS) { "The catalogue manifest declares an unsupported book format." }
        require(annotations.isEmpty() || format.equals("EPUB", ignoreCase = true)) {
            "EPUB annotations cannot be attached to a non-EPUB original."
        }
        return this
    }

    fun toJson(): String = JSONObject().apply {
        put("schemaVersion", schemaVersion)
        put("bookId", bookId)
        put("original", JSONObject().apply {
            put("objectKey", originalObjectKey)
            put("sha256", originalSha256.lowercase())
            put("sizeBytes", originalSizeBytes)
            put("displayName", displayName)
            put("mimeType", mimeType)
            put("format", format)
        })
        put("metadata", JSONObject().apply {
            put("title", title)
            put("author", author)
            put("description", description)
            putNullable("language", language)
            put("identifiers", JSONObject().apply { identifiers.toSortedMap().forEach { (key, value) -> put(key, value) } })
            putNullable("isbn", isbn)
            putNullable("asin", asin)
            putNullable("publisher", publisher)
            putNullable("publicationDate", publicationDate)
            putNullable("coverObjectKey", coverObjectKey)
            putNullable("coverSha256", coverSha256?.lowercase())
            put("series", series)
            putNullable("seriesNumber", seriesNumber)
        })
        putNullable("libraryState", libraryState?.let { state ->
            JSONObject().apply {
                put("state", state.state); put("importedAt", state.importedAtEpochMillis)
                putNullable("archivedAt", state.archivedAtEpochMillis); putNullable("trashedAt", state.trashedAtEpochMillis)
            }
        })
        put("collections", JSONArray().apply { collections.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) } })
        put("bookmarks", JSONArray().apply { bookmarks.forEach { item ->
            put(JSONObject().apply {
                put("id", item.id); put("position", item.position); put("label", item.label)
                put("createdAt", item.createdAtEpochMillis); putNullable("locator", item.locator)
            })
        } })
        put("annotations", JSONArray().apply { annotations.forEach { item ->
            put(JSONObject().apply {
                put("id", item.id); put("locatorJson", item.locatorJson); put("quote", item.quote)
                put("tintArgb", item.tintArgb); put("anchorVersion", item.anchorVersion)
                put("createdAt", item.createdAtEpochMillis); put("updatedAt", item.updatedAtEpochMillis)
            })
        } })
        putNullable("readingProgress", readingProgress?.let { p ->
            JSONObject().apply {
                put("position", p.position); put("progressPercent", p.progressPercent)
                put("epubScrollOffset", p.epubScrollOffset); putNullable("epubLocator", p.epubLocator)
                put("status", p.status); put("lastOpened", p.lastOpenedEpochMillis)
                put("revision", p.revision)
            }
        })
        put("listeningProgress", JSONArray().apply { listeningProgress.forEach { p ->
            put(JSONObject().apply {
                put("fileKey", p.fileKey); put("positionMs", p.positionMs); put("durationMs", p.durationMs)
                put("speed", p.speed.toDouble()); put("lastPlayed", p.lastPlayedEpochMillis)
                put("completed", p.completed); put("revision", p.revision)
                put("trackIndex", p.trackIndex)
            })
        } })
        if (audioBundleSnapshot != null) put("audioBundleSnapshot", audioBundleSnapshot)
        if (schemaVersion >= EDITIONS_VERSION) putNullable("workId", workId)
        put("updatedAt", updatedAtEpochMillis)
    }.toString()

    companion object {
        const val DEFAULT_VERSION = 3
        const val BUNDLE_VERSION = 4
        const val BUNDLE_PROGRESS_VERSION = 5
        const val EDITIONS_VERSION = 6
        const val CURRENT_VERSION = EDITIONS_VERSION
        private const val MAX_ANNOTATIONS = 5_000
        private const val MAX_LOCATOR_CHARS = 64 * 1024
        private const val MAX_QUOTE_CHARS = 20_000
        private val SUPPORTED_FORMATS = setOf("EPUB", "PDF", "MOBI", "COMIC_CBZ", "COMIC_CBR", "AUDIO", "AUDIO_BUNDLE")

        fun fromJson(source: String): CloudLibraryManifest {
            val root = JSONObject(source)
            val version = root.getInt("schemaVersion")
            require(version in 1..CURRENT_VERSION) { "Unsupported Crimson manifest version: $version" }
            val original = root.getJSONObject("original")
            val metadata = root.getJSONObject("metadata")
            val identifiersJson = metadata.optJSONObject("identifiers") ?: JSONObject()
            val identifiers = buildMap {
                val keys = identifiersJson.keys()
                while (keys.hasNext()) { val key = keys.next(); put(key, identifiersJson.getString(key)) }
            }
            val stateJson = root.optJSONObject("libraryState")
            val libraryState = stateJson?.let {
                ManifestLibraryState(it.getString("state"), it.getLong("importedAt"),
                    if (it.isNull("archivedAt")) null else it.getLong("archivedAt"),
                    if (it.isNull("trashedAt")) null else it.getLong("trashedAt"))
            }
            val progressJson = root.optJSONObject("readingProgress")
            val progress = progressJson?.let { ManifestReadingProgress(
                position = it.optInt("position"), progressPercent = it.optInt("progressPercent"),
                epubScrollOffset = it.optInt("epubScrollOffset"), epubLocator = it.optNullableString("epubLocator"),
                status = it.optString("status", "UNREAD"), lastOpenedEpochMillis = it.optLong("lastOpened"),
                revision = it.optLong("revision")
            ) }
            val collections = root.optJSONArray("collections").toManifestList { item ->
                ManifestCollection(item.getString("id"), item.getString("name"))
            }
            val bookmarks = root.optJSONArray("bookmarks").toManifestList { item ->
                ManifestBookmark(item.getString("id"), item.optInt("position"), item.optString("label"),
                    item.optLong("createdAt"), item.optNullableString("locator"))
            }
            val annotations = root.optJSONArray("annotations").toManifestList { item ->
                ManifestAnnotation(
                    id = item.getString("id"),
                    locatorJson = item.getString("locatorJson"),
                    quote = item.getString("quote"),
                    tintArgb = item.optInt("tintArgb"),
                    anchorVersion = item.optInt("anchorVersion", 1),
                    createdAtEpochMillis = item.optLong("createdAt"),
                    updatedAtEpochMillis = item.optLong("updatedAt")
                )
            }
            val audioFormat = original.getString("format")
            if ((audioFormat.equals("AUDIO", ignoreCase = true) || audioFormat.equals("AUDIO_BUNDLE", ignoreCase = true)) && root.has("listeningProgress")) {
                val entries = root.getJSONArray("listeningProgress")
                require(entries.length() <= 1) { "An audiobook can have at most one checkpoint." }
                for (i in 0 until entries.length()) {
                    val item = entries.getJSONObject(i)
                    require(item.get("fileKey") is String && item.get("completed") is Boolean && item.get("speed") is Number) {
                        "Invalid audiobook checkpoint field type."
                    }
                    for (field in listOf("positionMs", "durationMs", "lastPlayed", "revision")) {
                        val value = item.get(field)
                        require(value is Int || value is Long) { "Invalid audiobook checkpoint integer: $field." }
                    }
                    if (item.has("trackIndex")) {
                        val index = item.get("trackIndex")
                        require((index is Int || index is Long) && (index as Number).toLong() in 0L..Int.MAX_VALUE.toLong()) {
                            "Invalid audiobook checkpoint track index."
                        }
                    }
                }
            }
            val listening = root.optJSONArray("listeningProgress").toManifestList { item ->
                ManifestListeningProgress(item.getString("fileKey"), item.optLong("positionMs"),
                    item.optLong("durationMs"), item.optDouble("speed", 1.0).toFloat(),
                    item.optLong("lastPlayed"), item.optBoolean("completed"), item.optLong("revision"),
                    item.optInt("trackIndex", 0))
            }
            if (version < EDITIONS_VERSION) require(!root.has("workId")) { "Edition identity requires manifest version 6." }
            if (version >= EDITIONS_VERSION) require(root.has("workId") && (root.isNull("workId") || root.get("workId") is String)) { "Invalid edition work identity." }
            return CloudLibraryManifest(
                schemaVersion = version, bookId = root.getString("bookId"),
                originalObjectKey = original.getString("objectKey"), originalSha256 = original.getString("sha256"),
                originalSizeBytes = original.getLong("sizeBytes"), displayName = original.getString("displayName"),
                mimeType = original.getString("mimeType"), format = original.getString("format"),
                title = metadata.getString("title"), author = metadata.getString("author"),
                description = metadata.optString("description"), language = metadata.optNullableString("language"),
                identifiers = identifiers, isbn = metadata.optNullableString("isbn"),
                asin = metadata.optNullableString("asin"), publisher = metadata.optNullableString("publisher"),
                publicationDate = metadata.optNullableString("publicationDate"),
                coverObjectKey = metadata.optNullableString("coverObjectKey"),
                coverSha256 = metadata.optNullableString("coverSha256"), series = metadata.optString("series"),
                seriesNumber = if (metadata.isNull("seriesNumber")) null else metadata.optInt("seriesNumber"),
                collections = collections, bookmarks = bookmarks, annotations = annotations, readingProgress = progress,
                listeningProgress = listening, libraryState = libraryState,
                audioBundleSnapshot = if (root.has("audioBundleSnapshot")) {
                    val raw = root.get("audioBundleSnapshot")
                    require(raw is String) { "Invalid audiobook track mapping." }
                    raw
                } else null,
                workId = if (version >= EDITIONS_VERSION && !root.isNull("workId")) root.getString("workId") else null,
                updatedAtEpochMillis = root.getLong("updatedAt")
            )
        }

        private fun JSONObject.putNullable(key: String, value: Any?) { put(key, value ?: JSONObject.NULL) }
        private fun JSONObject.optNullableString(key: String): String? =
            if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
        private fun <T> JSONArray?.toManifestList(mapper: (JSONObject) -> T): List<T> {
            if (this == null) return emptyList()
            return (0 until length()).map { index -> mapper(getJSONObject(index)) }
        }
    }
}

data class ManifestLibraryState(
    val state: String, val importedAtEpochMillis: Long,
    val archivedAtEpochMillis: Long?, val trashedAtEpochMillis: Long?
)

data class ManifestCollection(val id: String, val name: String)
data class ManifestBookmark(val id: String, val position: Int, val label: String, val createdAtEpochMillis: Long, val locator: String? = null)
data class ManifestAnnotation(
    val id: String,
    val locatorJson: String,
    val quote: String,
    val tintArgb: Int,
    val anchorVersion: Int,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long
)
data class ManifestReadingProgress(
    val position: Int, val progressPercent: Int, val epubScrollOffset: Int, val epubLocator: String?,
    val status: String, val lastOpenedEpochMillis: Long, val revision: Long
)
data class ManifestListeningProgress(
    val fileKey: String, val positionMs: Long, val durationMs: Long, val speed: Float,
    val lastPlayedEpochMillis: Long, val completed: Boolean, val revision: Long,
    val trackIndex: Int = 0
)
