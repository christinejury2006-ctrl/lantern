package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.audiocloud.PortableAudioQueue
import com.crimsonlibrary.app.audiocloud.PortableQueueTrack
import org.junit.Assert.*
import org.junit.Test

class CloudQueueSourcesTest {
    private val first = PortableQueueTrack("book", "a".repeat(64), 1024, "AUDIO_BUNDLE", 0)
    private fun queue(rows: List<PortableQueueTrack>) = PortableAudioQueue(rows, 0, 0, 1f, 0, false, 1)

    @Test fun multiTrackBundlePreparesOneSource() {
        val list = CloudQueueSources.uniqueSources(queue(listOf(first, first.copy(track = 1), first.copy(track = 2))))
        assertEquals(listOf(first), list)
    }

    @Test fun conflictingEntriesFailBeforePreparingAnySource() {
        assertThrows(IllegalArgumentException::class.java) {
            CloudQueueSources.uniqueSources(queue(listOf(first, first.copy(sha256 = "b".repeat(64)))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CloudQueueSources.uniqueSources(queue(listOf(first, first.copy(bytes = 123))))
        }
    }
}
