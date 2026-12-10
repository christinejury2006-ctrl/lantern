package com.crimsonlibrary.app.audiocloud

import org.junit.Assert.*
import org.junit.Test

class PortableAudioQueueTest {
    private val queue = PortableAudioQueue(listOf(
        PortableQueueTrack("book-1", "a".repeat(64), 1234, "AUDIO_BUNDLE", 1),
        PortableQueueTrack("book-2", "b".repeat(64), 42, "AUDIO", 0)
    ), 1, 9876, 1.25f, 2, true, 123)

    @Test fun roundTripPreservesOrderAndPlaybackStateWithoutPaths() {
        val encoded = PortableAudioQueueCodec.encode(queue)
        assertEquals(queue, PortableAudioQueueCodec.decode(encoded))
        assertFalse(encoded.contains("/data/"))
    }

    @Test fun rejectsUnsafeOrOutOfRangeState() {
        assertThrows(IllegalArgumentException::class.java) { PortableAudioQueueCodec.encode(queue.copy(current = 2)) }
        assertThrows(IllegalArgumentException::class.java) { PortableAudioQueueCodec.encode(queue.copy(tracks = listOf(queue.tracks[0].copy(bookId = "../bad")))) }
        assertThrows(IllegalArgumentException::class.java) { PortableAudioQueueCodec.encode(queue.copy(tracks = listOf(queue.tracks[1].copy(track = 1)))) }
        assertThrows(IllegalArgumentException::class.java) { PortableAudioQueueCodec.encode(queue.copy(speed = Float.NaN)) }
    }
}
