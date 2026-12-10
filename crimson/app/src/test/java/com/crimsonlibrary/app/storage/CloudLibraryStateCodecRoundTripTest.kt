package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.CollectionBook
import com.crimsonlibrary.app.LibraryCollection
import com.crimsonlibrary.app.RecommendationDecision
import com.crimsonlibrary.app.WorkEditionLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CloudLibraryStateCodecRoundTripTest {
    private fun sample() = CloudLibraryState(
        collections = listOf(LibraryCollection("collection-1", "Favorites")),
        memberships = listOf(CollectionBook("collection-1", "book-1")),
        recommendationDecisions = listOf(
            RecommendationDecision(
                volumeId = "google-volume-1",
                workKey = "isbn:9780000000001",
                title = "A Saved Book",
                author = "A. Writer",
                decision = "SAVED",
                updatedAt = 1234L,
                metadataJson = """{"id":"google-volume-1","title":"A Saved Book"}"""
            )
        ),
        editionLinks = listOf(
            WorkEditionLink("book-1", "123e4567-e89b-12d3-a456-426614174000")
        ),
        recommendationGenreIds = listOf("fantasy", "dark_romance"),
        updatedAtEpochMillis = 5678L
    )

    @Test fun deviceWideLibraryStateRoundTripsEveryCollectionDecisionEditionAndGenre() {
        val encoded = CloudLibraryStateCodec.encode(sample())
        val restored = CloudLibraryStateCodec.decode(encoded.bytes, encoded.sha256)

        assertEquals(sample(), restored)
        assertEquals(listOf("fantasy", "dark_romance"), restored.recommendationGenreIds)
        assertEquals("SAVED", restored.recommendationDecisions.single().decision)
        assertEquals("123e4567-e89b-12d3-a456-426614174000", restored.editionLinks.single().workId)
    }

    @Test fun modifiedGlobalStatePayloadFailsIntegrityCheck() {
        val encoded = CloudLibraryStateCodec.encode(sample())
        val modified = encoded.bytes.copyOf().apply {
            val index = indexOfFirst { it == 'F'.code.toByte() }
            require(index >= 0)
            this[index] = 'X'.code.toByte()
        }

        assertThrows(IllegalArgumentException::class.java) {
            CloudLibraryStateCodec.decode(modified, encoded.sha256)
        }
    }

    @Test fun duplicateOrUnknownGenreIdsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            sample().copy(recommendationGenreIds = listOf("fantasy", "fantasy"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            sample().copy(recommendationGenreIds = listOf("Fantasy"))
        }
    }
}
