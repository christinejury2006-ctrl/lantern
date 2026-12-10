package com.crimsonlibrary.app.storage

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class StorageCoordinatorTest {
    private val mib = 1024L * 1024L

    @Test fun simultaneousReservationsCannotEachClaimTheSameCapacity() {
        val coordinator = StorageCoordinator { 800 * mib }
        val pool = Executors.newFixedThreadPool(2)
        try {
            val start = CountDownLatch(1)
            val tasks = (1..2).map {
                pool.submit<StorageCoordinator.Admission> {
                    start.await()
                    coordinator.reserve(150 * mib, confirmedOverPreferred = true)
                }
            }
            start.countDown()
            val results = tasks.map { it.get(5, TimeUnit.SECONDS) }
            assertEquals(1, results.count { it is StorageCoordinator.Admission.Granted })
            assertEquals(1, results.count { it is StorageCoordinator.Admission.Rejected })
            (results.single { it is StorageCoordinator.Admission.Granted } as StorageCoordinator.Admission.Granted).reservation.close()
            assertTrue(coordinator.reserve(150 * mib, true) is StorageCoordinator.Admission.Granted)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun reservationHonorsConfirmationAndCannotOverrideHardLimit() {
        val coordinator = StorageCoordinator { 190 * mib }
        assertEquals(StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION,
            (coordinator.reserve(20 * mib) as StorageCoordinator.Admission.Rejected).decision)
        val granted = coordinator.reserve(20 * mib, true) as StorageCoordinator.Admission.Granted
        assertEquals(StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD,
            (coordinator.reserve(814 * mib, true) as StorageCoordinator.Admission.Rejected).decision)
        granted.reservation.close()
        granted.reservation.close() // safe on cancellation paths
    }

    @Test fun readLeasesAndEvictionsAreMutuallyExclusive() {
        val coordinator = StorageCoordinator { 0 }
        val evidence = StorageCoordinator.EvictionEvidence(true, false, false)
        val first = requireNotNull(coordinator.acquireReader("book/one"))
        val second = requireNotNull(coordinator.acquireReader("book/one"))
        assertNull(coordinator.acquireEviction("book/one", evidence))
        first.close()
        first.close()
        assertNull(coordinator.acquireEviction("book/one", evidence))
        second.close()
        val eviction = requireNotNull(coordinator.acquireEviction("book/one", evidence))
        assertNull(coordinator.acquireReader("book/one"))
        assertNull(coordinator.acquireEviction("book/one", evidence))
        assertNotNull(coordinator.acquireReader("book/two"))
        eviction.close()
        eviction.close()
        assertNotNull(coordinator.acquireReader("book/one"))
    }

    @Test fun unsafeEvidenceNeverPermitsEviction() {
        val coordinator = StorageCoordinator { 0 }
        assertNull(coordinator.acquireEviction("book", StorageCoordinator.EvictionEvidence(false, false, false)))
        assertNull(coordinator.acquireEviction("book", StorageCoordinator.EvictionEvidence(true, true, false)))
        assertNull(coordinator.acquireEviction("book", StorageCoordinator.EvictionEvidence(true, false, true)))
        assertNotNull(coordinator.acquireReader("book"))
    }

    @Test fun inventoryFailureAndOverflowFailClosed() {
        val bad = StorageCoordinator { -1 }
        assertThrows(IllegalArgumentException::class.java) { bad.reserve(1) }
        val huge = StorageCoordinator { Long.MAX_VALUE - 1 }
        assertEquals(StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD,
            (huge.reserve(10, true) as StorageCoordinator.Admission.Rejected).decision)
    }
}
