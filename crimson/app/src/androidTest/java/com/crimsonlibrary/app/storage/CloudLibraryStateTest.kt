package com.crimsonlibrary.app.storage

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crimsonlibrary.app.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.json.JSONObject
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudLibraryStateTest {
    @Test fun globalStateRoundTripsAndMergesWithoutReplacingNewerLocalChoices() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        try {
            val dao = db.library()
            dao.add(Book("book-a", "Book A", "Author"), BookFile("file-a", "book-a", "EPUB", ".cloud-only-a", 100, "a".repeat(64)))
            dao.createCollection("Favorites")
            val collection = dao.allCollections().single()
            dao.addToCollection(CollectionBook(collection.id, "book-a"))
            dao.saveRecommendationDecision(RecommendationDecision("vol-1", "work-1", "Saved title", "Author", "SAVED", 10, "{\"source\":\"google\"}"))
            dao.saveRecommendationDecision(RecommendationDecision("vol-2", "work-2", "Removed title", "Author", "REMOVED", 15))
            dao.insertWorkEditionLink(WorkEditionLink("book-a", "00000000-0000-0000-0000-000000000001"))
            val encoded = CloudLibraryStateCodec.encode(dao.exportCloudLibraryState().copy(
                recommendationGenreIds = listOf("fantasy", "romance")
            ))
            val decoded = CloudLibraryStateCodec.decode(encoded.bytes, encoded.sha256)
            assertThrows(IllegalArgumentException::class.java) {
                CloudLibraryStateCodec.decode(encoded.bytes, "0".repeat(64))
            }
            assertEquals(1, decoded.collections.size)
            assertEquals(1, decoded.memberships.size)
            assertEquals("SAVED", decoded.recommendationDecisions.single { it.volumeId == "vol-1" }.decision)
            assertEquals("REMOVED", decoded.recommendationDecisions.single { it.volumeId == "vol-2" }.decision)
            assertEquals(listOf("fantasy", "romance"), decoded.recommendationGenreIds)
            assertEquals("00000000-0000-0000-0000-000000000001", decoded.editionLinks.single().workId)

            dao.saveRecommendationDecision(RecommendationDecision("vol-1", "work-1", "Saved title", "Author", "DISMISSED", 20))
            dao.mergeCloudLibraryState(decoded)
            assertEquals("DISMISSED", dao.recommendationDecision("vol-1")!!.decision)
            assertEquals(1, dao.allCollections().size)
            assertEquals(1, dao.allCollectionBooks().size)
            assertEquals(1, dao.allWorkEditionLinks().size)
        } finally { db.close() }
    }

    @Test fun parserRejectsMissingRequiredAndWrongTypedArrays() {
        val missingCollections = JSONObject().put("schemaVersion", CloudLibraryState.CURRENT_VERSION)
            .put("updatedAt", 1).toString()
        assertThrows(IllegalArgumentException::class.java) { CloudLibraryState.fromJson(missingCollections) }
        val wrongType = JSONObject().put("schemaVersion", CloudLibraryState.CURRENT_VERSION)
            .put("updatedAt", 1).put("collections", "not-an-array").toString()
        assertThrows(IllegalArgumentException::class.java) { CloudLibraryState.fromJson(wrongType) }
    }

    @Test fun rejectsDuplicateOrDanglingGlobalMemberships() {
        assertThrows(IllegalArgumentException::class.java) {
            CloudLibraryState(collections = listOf(LibraryCollection("c", "Reading")),
                memberships = listOf(com.crimsonlibrary.app.CollectionBook("missing", "book")),
                updatedAtEpochMillis = 1)
        }
    }
}
