package com.crimsonlibrary.app.audiocloud

import org.junit.Assert.assertThrows
import org.junit.Test

class AudioQueueIdentityTest {
    @Test fun acceptsOnlyMatchingStandaloneAudioIdentity() {
        validateQueueTrackIdentity("file-1", "book-1", "book-1", "AUDIO", 0, "a".repeat(64), "a".repeat(64), 100, 100)
        assertThrows(IllegalArgumentException::class.java) {
            validateQueueTrackIdentity("file-1:0", "book-1", "book-1", "AUDIO", 0, "a".repeat(64), "a".repeat(64), 100, 100)
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateQueueTrackIdentity("file-1", "book-1", "book-1", "AUDIO", 1, "a".repeat(64), "a".repeat(64), 100, 100)
        }
    }

    @Test fun acceptsBundleMediaIdOnlyWhenTrackSuffixMatchesMetadata() {
        validateQueueTrackIdentity("file-2:3", "book-2", "book-2", "AUDIO_BUNDLE", 3, "b".repeat(64), "b".repeat(64), 200, 200)
        assertThrows(IllegalArgumentException::class.java) {
            validateQueueTrackIdentity("file-2:2", "book-2", "book-2", "AUDIO_BUNDLE", 3, "b".repeat(64), "b".repeat(64), 200, 200)
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateQueueTrackIdentity("file-2", "book-2", "book-2", "AUDIO_BUNDLE", 0, "b".repeat(64), "b".repeat(64), 200, 200)
        }
    }

    @Test fun rejectsCrossBookAndOutOfRangeTrackIdentity() {
        assertThrows(IllegalArgumentException::class.java) {
            validateQueueTrackIdentity("file-3:0", "book-a", "book-b", "AUDIO_BUNDLE", 0, "b".repeat(64), "b".repeat(64), 200, 200)
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateQueueTrackIdentity("file-3:200", "book-a", "book-a", "AUDIO_BUNDLE", 200, "b".repeat(64), "b".repeat(64), 200, 200)
        }
    }
    @Test fun rejectsAQueueItemBuiltFromAnOlderArchiveWithTheSameMediaId() {
        assertThrows(IllegalArgumentException::class.java) {
            validateQueueTrackIdentity("file-9:1", "book-9", "book-9", "AUDIO_BUNDLE", 1,
                "a".repeat(64), "b".repeat(64), 200, 200)
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateQueueTrackIdentity("file-9:1", "book-9", "book-9", "AUDIO_BUNDLE", 1,
                "b".repeat(64), "b".repeat(64), 199, 200)
        }
    }

}
