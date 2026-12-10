package com.crimsonlibrary.app.storage

import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SharedStorageAdmissionTest {
    @get:Rule val temp = TemporaryFolder()
    private val mib = 1024L * 1024L

    private fun fileWithSize(path: File, bytes: Long) {
        path.parentFile!!.mkdirs()
        RandomAccessFile(path, "rw").use { it.setLength(bytes) }
    }

    @Test fun sharedCoordinatorIncludesRetainedFilesAndInflightReservations() {
        val files = temp.newFolder("files")
        val cache = temp.newFolder("cache")
        fileWithSize(File(files, "originals/existing"), 180 * mib)
        fileWithSize(File(files, "covers/existing.png"), 10 * mib)
        fileWithSize(File(cache, "interrupted.partial"), 5 * mib)
        val first = StorageMutationGate.coordinator(files, cache)
        val second = StorageMutationGate.coordinator(files, cache)
        assertSame(first, second)
        val active = first.reserve(4 * mib) as StorageCoordinator.Admission.Granted
        fileWithSize(File(cache, "active.partial"), 2 * mib)
        val rejected = second.reserve(mib) as StorageCoordinator.Admission.Rejected
        assertEquals(StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION, rejected.decision)
        active.reservation.close()
        val next = second.reserve(mib)
        assertTrue(next is StorageCoordinator.Admission.Granted)
        (next as StorageCoordinator.Admission.Granted).reservation.close()
    }
}
