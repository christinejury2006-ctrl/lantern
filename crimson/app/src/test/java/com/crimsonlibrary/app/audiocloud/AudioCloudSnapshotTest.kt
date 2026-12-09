package com.crimsonlibrary.app.audiocloud

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AudioCloudSnapshotTest {
    private fun snapshot(): AudioCloudSnapshot {
        val first = AudioCloudBundle(
            "book-1", "book-1", "a".repeat(64), 100,
            listOf(AudioCloudTrack(0, "01.mp3", 20, "b".repeat(64)), AudioCloudTrack(1, "02.mp3", 30, "c".repeat(64))),
            listOf(AudioCloudProgress(0, 100, 200, 1.25, false, 4, 500), AudioCloudProgress(1, 300, 400, 1.5, true, 5, 600))
        )
        val second = AudioCloudBundle("book-2", "book-2", "d".repeat(64), 200,
            listOf(AudioCloudTrack(0, "track.wav", 40, "e".repeat(64))), emptyList())
        return AudioCloudSnapshot(listOf(first, second), AudioCloudQueue(
            listOf(AudioCloudQueueEntry("book-1", 1), AudioCloudQueueEntry("book-2", 0), AudioCloudQueueEntry("book-1", 1)),
            1, 250, 1.25, 9
        ))
    }

    @Test fun groupedTracksProgressAndQueueRoundTrip() {
        val source = snapshot()
        assertEquals(source, AudioCloudSnapshotCodec.decode(AudioCloudSnapshotCodec.encode(source)))
    }

    @Test fun missingBooksAndTracksCannotEnterQueue() {
        val source = snapshot()
        val queue = source.queue!!
        assertThrows(IllegalArgumentException::class.java) {
            AudioCloudSnapshotCodec.encode(source.copy(queue = queue.copy(entries = listOf(AudioCloudQueueEntry("missing", 0)), currentIndex = 0)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AudioCloudSnapshotCodec.encode(source.copy(queue = queue.copy(entries = listOf(AudioCloudQueueEntry("book-1", 99)), currentIndex = 0)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AudioCloudSnapshotCodec.encode(source.copy(queue = queue.copy(currentIndex = 3)))
        }
    }

    @Test fun duplicateProgressUnsafePathsAndNonfiniteSpeedAreRejected() {
        val source = snapshot()
        val bundle = source.bundles.first()
        fun withBundle(changed: AudioCloudBundle) = source.copy(bundles = listOf(changed, source.bundles[1]))
        assertThrows(IllegalArgumentException::class.java) {
            AudioCloudSnapshotCodec.encode(withBundle(bundle.copy(progress = listOf(bundle.progress[0], bundle.progress[0]))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AudioCloudSnapshotCodec.encode(withBundle(bundle.copy(tracks = listOf(bundle.tracks[0].copy(entryName = "../escape.mp3"), bundle.tracks[1]))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AudioCloudSnapshotCodec.encode(withBundle(bundle.copy(progress = listOf(bundle.progress[0].copy(speed = Double.NaN)))))
        }
    }

    @Test fun verifiesArchiveAndTrackMappingBeforeApplyingProgress() {
        val bundle = snapshot().bundles.first()
        val indexed = AudioBundleArchiveIndex.Index(bundle.archiveSha256, bundle.archiveSizeBytes,
            bundle.tracks.map { AudioBundleArchiveIndex.Track(it.index, it.entryName, it.sizeBytes, it.sha256) })
        AudioCloudSnapshotCodec.validateArchiveMapping(bundle, indexed)
        assertThrows(IllegalArgumentException::class.java) {
            AudioCloudSnapshotCodec.validateArchiveMapping(bundle, indexed.copy(archiveSha256 = "f".repeat(64)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AudioCloudSnapshotCodec.validateArchiveMapping(bundle, indexed.copy(tracks = indexed.tracks.reversed()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AudioCloudSnapshotCodec.validateArchiveMapping(bundle, indexed.copy(tracks = listOf(indexed.tracks[0], indexed.tracks[1].copy(sha256 = "f".repeat(64)))))
        }
    }

    @Test fun futureVersionsMalformedQueueAndOversizeInputFailClosed() {
        val json = AudioCloudSnapshotCodec.encode(snapshot())
        assertThrows(IllegalArgumentException::class.java) {
            AudioCloudSnapshotCodec.decode(JSONObject(json).put("version", 2).toString())
        }
        assertThrows(org.json.JSONException::class.java) {
            AudioCloudSnapshotCodec.decode(JSONObject(json).put("queue", "bad").toString())
        }
        assertThrows(IllegalArgumentException::class.java) { AudioCloudSnapshotCodec.decode("x".repeat(2 * 1024 * 1024 + 1)) }
    }
    @Test fun malformedScalarTypesAndMissingQueueIndexFailClosed() {
        val json = AudioCloudSnapshotCodec.encode(snapshot())
        fun root() = JSONObject(json)
        val changes: List<(JSONObject) -> Unit> = listOf(
            { it.put("version", "1") },
            { it.put("version", 1.5) },
            { it.getJSONArray("bundles").getJSONObject(0).put("archiveSizeBytes", 1.5) },
            { it.getJSONArray("bundles").getJSONObject(0).put("bookId", 1) },
            { it.getJSONArray("bundles").getJSONObject(0).getJSONArray("tracks").getJSONObject(0).put("index", 4294967296L) },
            { it.getJSONArray("bundles").getJSONObject(0).getJSONArray("progress").getJSONObject(0).put("positionMs", "100") },
            { it.getJSONArray("bundles").getJSONObject(0).getJSONArray("progress").getJSONObject(0).put("completed", "false") },
            { it.getJSONObject("queue").put("speed", "1.25") },
            { it.getJSONObject("queue").remove("currentIndex") }
        )
        changes.forEach { change ->
            val document = root().also(change).toString()
            assertThrows(IllegalArgumentException::class.java) { AudioCloudSnapshotCodec.decode(document) }
        }
    }

    @Test fun emptyQueueRequiresAnExplicitNullCurrentIndex() {
        val source = snapshot().copy(queue = AudioCloudQueue(emptyList(), null, 0, 1.0, 0))
        assertEquals(source, AudioCloudSnapshotCodec.decode(AudioCloudSnapshotCodec.encode(source)))
        val missing = JSONObject(AudioCloudSnapshotCodec.encode(source))
        missing.getJSONObject("queue").remove("currentIndex")
        assertThrows(IllegalArgumentException::class.java) { AudioCloudSnapshotCodec.decode(missing.toString()) }
    }

}
