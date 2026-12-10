package com.crimsonlibrary.app.storage

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CloudLibraryStateTest {
    private fun manifest(state: ManifestLibraryState? = null) = CloudLibraryManifest(
        bookId = "book", originalObjectKey = "book", originalSha256 = "a".repeat(64),
        originalSizeBytes = 100, displayName = "book.epub", mimeType = "application/epub+zip",
        format = "EPUB", title = "A book", author = "An author", libraryState = state,
        updatedAtEpochMillis = 500
    )

    @Test fun archivedAndTrashedLifecycleRoundTrips() {
        val state = ManifestLibraryState("TRASHED", 100, 200, 300)
        assertEquals(state, CloudLibraryManifest.fromJson(manifest(state).toJson()).libraryState)
    }

    @Test fun oldManifestsWithoutLifecycleRemainReadable() {
        val legacy = JSONObject(manifest().toJson()).apply { remove("libraryState") }.toString()
        assertNull(CloudLibraryManifest.fromJson(legacy).libraryState)
    }

    @Test fun invalidStateAndNegativeTimestampsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { manifest(ManifestLibraryState("UNKNOWN", 0, null, null)) }
        assertThrows(IllegalArgumentException::class.java) { manifest(ManifestLibraryState("ACTIVE", -1, null, null)) }
        assertThrows(IllegalArgumentException::class.java) { manifest(ManifestLibraryState("ARCHIVED", 1, -1, null)) }
    }
}
