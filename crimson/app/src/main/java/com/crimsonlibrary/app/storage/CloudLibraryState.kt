package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.CollectionBook
import com.crimsonlibrary.app.LibraryCollection
import com.crimsonlibrary.app.RecommendationDecision
import com.crimsonlibrary.app.WorkEditionLink
import org.json.JSONArray
import org.json.JSONObject

/** Global library state that cannot be represented faithfully by independent book manifests. */
data class CloudLibraryState(
    val schemaVersion: Int = CURRENT_VERSION,
    val collections: List<LibraryCollection> = emptyList(),
    val memberships: List<CollectionBook> = emptyList(),
    val recommendationDecisions: List<RecommendationDecision> = emptyList(),
    val editionLinks: List<WorkEditionLink> = emptyList(),
    val updatedAtEpochMillis: Long
) {
    init {
        require(schemaVersion == CURRENT_VERSION) { "Unsupported global library-state version." }
        require(updatedAtEpochMillis >= 0)
        require(collections.size <= MAX_COLLECTIONS && memberships.size <= MAX_MEMBERSHIPS &&
            recommendationDecisions.size <= MAX_DECISIONS && editionLinks.size <= MAX_EDITION_LINKS) {
            "Global library state exceeds its safety limits."
        }
        require(collections.map { it.id }.distinct().size == collections.size &&
            collections.map { it.name.trim().lowercase() }.distinct().size == collections.size)
        require(collections.all { it.id.isNotBlank() && it.name.isNotBlank() && it.name.length <= 80 })
        require(memberships.distinct().size == memberships.size &&
            memberships.all { member -> collections.any { it.id == member.collectionId } && member.bookId.isNotBlank() })
        require(recommendationDecisions.map { it.volumeId }.distinct().size == recommendationDecisions.size)
        require(recommendationDecisions.all { it.volumeId.isNotBlank() && it.workKey.isNotBlank() &&
            it.title.isNotBlank() && it.author.length <= 512 && it.decision in setOf("SAVED", "OWNED", "DISMISSED") &&
            it.updatedAt >= 0 && (it.metadataJson?.length ?: 0) <= MAX_METADATA_CHARS })
        require(editionLinks.map { it.bookId }.distinct().size == editionLinks.size &&
            editionLinks.all { it.bookId.isNotBlank() && it.workId.matches(WORK_ID) })
    }

    fun toJson(): String {
        val encoded = JSONObject().apply {
            put("schemaVersion", schemaVersion)
            put("updatedAt", updatedAtEpochMillis)
            put("collections", JSONArray().apply { collections.forEach { put(JSONObject()
                .put("id", it.id).put("name", it.name)) } })
            put("memberships", JSONArray().apply { memberships.forEach { put(JSONObject()
                .put("collectionId", it.collectionId).put("bookId", it.bookId)) } })
            put("recommendationDecisions", JSONArray().apply { recommendationDecisions.forEach { item -> put(JSONObject().apply {
                put("volumeId", item.volumeId); put("workKey", item.workKey); put("title", item.title)
                put("author", item.author); put("decision", item.decision); put("updatedAt", item.updatedAt)
                putNullable("metadataJson", item.metadataJson)
            }) } })
            put("editionLinks", JSONArray().apply { editionLinks.forEach { put(JSONObject()
                .put("bookId", it.bookId).put("workId", it.workId)) } })
        }.toString()
        require(encoded.toByteArray(Charsets.UTF_8).size.toLong() in 1L..MAX_BYTES) {
            "Global library-state backup exceeds the 2 MiB safety limit."
        }
        return encoded
    }

    companion object {
        const val CURRENT_VERSION = 1
        const val MAX_COLLECTIONS = 500
        const val MAX_MEMBERSHIPS = 100_000
        const val MAX_DECISIONS = 20_000
        const val MAX_EDITION_LINKS = 50_000
        const val MAX_METADATA_CHARS = 256_000
        const val MAX_BYTES = 2L * 1024L * 1024L
        private val WORK_ID = Regex("(?i)^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

        fun fromJson(raw: String): CloudLibraryState {
            require(raw.toByteArray(Charsets.UTF_8).size.toLong() in 1L..MAX_BYTES)
            val json = JSONObject(raw)
            require(json.getInt("schemaVersion") == CURRENT_VERSION)
            fun array(key: String, max: Int): JSONArray {
                val rows = json.optJSONArray(key)
                if (rows == null) {
                    require(!json.has(key) && key in setOf("memberships", "recommendationDecisions", "editionLinks")) {
                        "Global library-state field $key must be an array."
                    }
                    return JSONArray()
                }
                require(rows.length() <= max) { "Global library-state field $key exceeds its safety limit." }
                return rows
            }
            val collections = array("collections", MAX_COLLECTIONS).let { rows ->
                List(rows.length()) { i -> rows.getJSONObject(i).let { LibraryCollection(it.getString("id"), it.getString("name")) } }
            }
            val memberships = array("memberships", MAX_MEMBERSHIPS).let { rows ->
                List(rows.length()) { i -> rows.getJSONObject(i).let { CollectionBook(it.getString("collectionId"), it.getString("bookId")) } }
            }
            val decisions = array("recommendationDecisions", MAX_DECISIONS).let { rows ->
                List(rows.length()) { i -> rows.getJSONObject(i).let { RecommendationDecision(
                    volumeId = it.getString("volumeId"), workKey = it.getString("workKey"),
                    title = it.getString("title"), author = it.optString("author", ""),
                    decision = it.getString("decision"), updatedAt = it.getLong("updatedAt"),
                    metadataJson = it.optString("metadataJson").takeUnless { value -> value == "null" || value.isEmpty() }
                ) } }
            }
            val links = array("editionLinks", MAX_EDITION_LINKS).let { rows ->
                List(rows.length()) { i -> rows.getJSONObject(i).let { WorkEditionLink(it.getString("bookId"), it.getString("workId")) } }
            }
            return CloudLibraryState(collections = collections, memberships = memberships,
                recommendationDecisions = decisions, editionLinks = links,
                updatedAtEpochMillis = json.getLong("updatedAt"))
        }

        private fun JSONObject.putNullable(key: String, value: String?) {
            if (value == null) put(key, JSONObject.NULL) else put(key, value)
        }
    }
}

/** Merge global state without deleting newer local decisions or replacing existing identities. */
suspend fun com.crimsonlibrary.app.LibraryDao.exportCloudLibraryState(): CloudLibraryState =
    CloudLibraryState(collections = allCollections(), memberships = allCollectionBooks(),
        recommendationDecisions = allRecommendationDecisions(), editionLinks = allWorkEditionLinks(),
        updatedAtEpochMillis = System.currentTimeMillis())

suspend fun com.crimsonlibrary.app.LibraryDao.mergeCloudLibraryState(state: CloudLibraryState) {
    // Each operation is idempotent. Existing local collections are matched by name, not blindly
    // replaced by a remote ID that may already belong to another collection on this device.
    val collectionIds = mutableMapOf<String, String>()
    state.collections.forEach { remote ->
        val local = collectionByName(remote.name)
        val target = local ?: LibraryCollection(
            if (collectionById(remote.id) == null) remote.id else java.util.UUID.randomUUID().toString(),
            remote.name
        ).also { insertManifestCollection(it) }
        collectionIds[remote.id] = target.id
    }
    state.memberships.forEach { remote ->
        val collectionId = collectionIds[remote.collectionId] ?: return@forEach
        if (getBook(remote.bookId) != null) addToCollection(CollectionBook(collectionId, remote.bookId))
    }
    state.recommendationDecisions.forEach { remote ->
        val local = recommendationDecision(remote.volumeId)
        if (local == null || remote.updatedAt > local.updatedAt) saveRecommendationDecision(remote)
    }
    state.editionLinks.forEach { remote ->
        if (getBook(remote.bookId) != null && workEditionLink(remote.bookId) == null) {
            // Explicit user-confirmed links are only restored when the book exists. Do not
            // silently replace a local relationship established on this device.
            insertWorkEditionLink(remote)
        }
    }
}
