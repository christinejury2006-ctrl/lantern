package com.crimsonlibrary.app.storage

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class BoundedCloudDownloadTest {
    @Test fun copiesExactlyTheDeclaredPayloadAndReportsProgress() {
        val bytes = ByteArray(100_000) { (it % 251).toByte() }
        val output = ByteArrayOutputStream()
        val progress = mutableListOf<Long>()
        assertEquals(bytes.size.toLong(), BoundedCloudDownload.copy(ByteArrayInputStream(bytes), output, bytes.size.toLong()) { progress += it })
        assertArrayEquals(bytes, output.toByteArray())
        assertEquals(bytes.size.toLong(), progress.last())
    }

    @Test fun oversizedStreamNeverWritesPastDeclaredSize() {
        val output = ByteArrayOutputStream()
        try {
            BoundedCloudDownload.copy(ByteArrayInputStream(ByteArray(100_000)), output, 70_000)
            fail("Expected an overrun to fail")
        } catch (_: IllegalStateException) {
            assertTrue(output.size() <= 70_000)
        }
    }

    @Test fun truncatedStreamIsRejected() {
        try {
            BoundedCloudDownload.copy(ByteArrayInputStream(ByteArray(5)), ByteArrayOutputStream(), 6)
            fail("Expected an incomplete payload to fail")
        } catch (_: IllegalStateException) { }
    }

    @Test fun objectTypesHaveDistinctSizeLimits() {
        val mib = 1024L * 1024L
        assertEquals(2 * mib, BoundedCloudDownload.validatedSize("manifest", 2 * mib))
        assertEquals(2 * mib, BoundedCloudDownload.validatedSize("audio_queue", 2 * mib))
        assertEquals(2 * mib, BoundedCloudDownload.validatedSize(GoogleDriveStorageProvider.LIBRARY_STATE_TYPE, 2 * mib))
        assertEquals(8 * mib, BoundedCloudDownload.validatedSize("cover", 8 * mib))
        for ((type, size) in listOf("manifest" to 2 * mib + 1, "audio_queue" to 2 * mib + 1,
            GoogleDriveStorageProvider.LIBRARY_STATE_TYPE to 2 * mib + 1, "cover" to 8 * mib + 1,
            "original" to StorageBudgetPolicy.PROTECTION_THRESHOLD_BYTES, "original" to 0L)) {
            try {
                BoundedCloudDownload.validatedSize(type, size)
                fail("Expected $type size $size to be rejected")
            } catch (_: IllegalArgumentException) { }
        }
    }
}
