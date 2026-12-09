package com.crimsonlibrary.app.storage

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SingleAudioManifestTest {
    private fun fixture() = CloudLibraryManifest(
        bookId = "book-1", originalObjectKey = "book-1", originalSha256 = "a".repeat(64), originalSizeBytes = 100,
        displayName = "book.m4b", mimeType = "audio/mp4", format = "AUDIO", title = "Book", author = "Author",
        listeningProgress = listOf(ManifestListeningProgress("file-1", 1000, 10000, 1.25f, 2000, false, 42)),
        updatedAtEpochMillis = 3000
    )
    private val remote = RemoteObject("google-drive", "remote", "book-1", "book.m4b", "audio/mp4", 100,
        "a".repeat(64), true, 3000, "AUDIO")

    @Test fun audiobookCheckpointRoundTripsAndBindsToOriginal() {
        val source = fixture()
        assertEquals(source, CloudLibraryManifest.fromJson(source.toJson()).validateFor(remote))
        assertThrows(IllegalArgumentException::class.java) { source.validateFor(remote.copy(sha256 = "b".repeat(64))) }
    }

    @Test fun multiTrackAndInvalidCheckpointAreRejected() {
        val source = fixture(); val checkpoint = source.listeningProgress.single()
        listOf(checkpoint.copy(trackIndex = 1), checkpoint.copy(positionMs = -1), checkpoint.copy(speed = Float.NaN),
            checkpoint.copy(speed = 4f), checkpoint.copy(revision = -1)).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) { source.copy(listeningProgress = listOf(invalid)) }
        }
        assertThrows(IllegalArgumentException::class.java) { source.copy(listeningProgress = listOf(checkpoint, checkpoint)) }
    }

    @Test fun malformedJsonCheckpointIsNotCoercedIntoValidState() {
        listOf<Pair<String, Any>>("positionMs" to "1000", "durationMs" to 3.5, "completed" to "false",
            "speed" to "1.25", "trackIndex" to 4294967296L).forEach { (key, value) ->
            val json = JSONObject(fixture().toJson())
            json.getJSONArray("listeningProgress").getJSONObject(0).put(key, value)
            assertThrows(IllegalArgumentException::class.java) { CloudLibraryManifest.fromJson(json.toString()) }
        }
    }
}
