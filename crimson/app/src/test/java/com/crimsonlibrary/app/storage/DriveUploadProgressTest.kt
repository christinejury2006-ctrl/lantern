package com.crimsonlibrary.app.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DriveUploadProgressTest {
    @Test fun missingRangeMeansNoBytesWereAcknowledged() {
        assertEquals(0L, DriveUploadProgress.acknowledgedOffset(null, 1_000L))
        assertEquals(0L, DriveUploadProgress.acknowledgedOffset("", 1_000L))
    }

    @Test fun convertsInclusiveDriveRangeToNextByteOffset() {
        assertEquals(524_288L, DriveUploadProgress.acknowledgedOffset("bytes=0-524287", 2_000_000L))
    }

    @Test fun rejectsMalformedRangeHeaders() {
        assertThrows(IllegalStateException::class.java) {
            DriveUploadProgress.acknowledgedOffset("0-524287", 2_000_000L)
        }
    }

    @Test fun rejectsNonZeroStartAndRangesBeyondTheFile() {
        assertThrows(IllegalArgumentException::class.java) {
            DriveUploadProgress.acknowledgedOffset("bytes=1-10", 2_000_000L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DriveUploadProgress.acknowledgedOffset("bytes=0-2000000", 2_000_000L)
        }
    }

    @Test fun rejectsZeroLengthUpload() {
        assertThrows(IllegalArgumentException::class.java) {
            DriveUploadProgress.acknowledgedOffset(null, 0L)
        }
    }
}
