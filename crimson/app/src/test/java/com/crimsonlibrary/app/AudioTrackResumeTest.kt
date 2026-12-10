package com.crimsonlibrary.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioTrackResumeTest {
    private fun saved(position: Long, duration: Long, completed: Boolean = false) =
        AudioTrackPosition("file", 1, position, duration, 1f, 1, completed, 1)

    @Test fun resumesUnfinishedTracksAndRestartsCompletedOnes() {
        assertEquals(0L, audioTrackResumePosition(null))
        assertEquals(4000L, audioTrackResumePosition(saved(4000, 9000)))
        assertEquals(0L, audioTrackResumePosition(saved(9000, 9000, true)))
        assertEquals(9000L, audioTrackResumePosition(saved(12000, 9000)))
        assertEquals(0L, audioTrackResumePosition(saved(-5, 9000)))
        assertEquals(4000L, audioTrackResumePosition(saved(4000, 0)))
    }
}
