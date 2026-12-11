package com.crimsonlibrary.app.storage

/**
 * In-process admission primitives. The inventory callback must include every managed byte,
 * including bytes already written by active reservations. Outstanding reservations are
 * counted in full as well: this intentionally over-counts in-flight writes rather than
 * allowing a writer to race a new admission. Writers must enforce their own byte limit.
 *
 * This is not a cross-process lock or a durable journal. Callers must hold a reservation
 * through publication/cleanup and hold read leases from before path handoff until close.
 */
internal class StorageCoordinator(private val inventoryBytes: () -> Long) {
    private val lock = Any()
    private val reservations = mutableMapOf<Long, Long>()
    private val readers = mutableMapOf<String, Int>()
    private val evictions = mutableSetOf<String>()
    private var nextReservation = 0L

    sealed class Admission {
        data class Granted(val reservation: Reservation) : Admission()
        data class Rejected(val decision: StorageBudgetPolicy.Decision) : Admission()
    }

    class Reservation internal constructor(private val release: () -> Unit) : AutoCloseable {
        override fun close() = release()
    }

    class Lease internal constructor(private val release: () -> Unit) : AutoCloseable {
        override fun close() = release()
    }

    data class EvictionEvidence(
        val verifiedRecoverableCopy: Boolean,
        val hasUnsyncedChanges: Boolean,
        val pinned: Boolean
    )

    /** Check and reserve atomically; threshold confirmation never overrides the hard cap. */
    fun reserve(bytes: Long, confirmedOverPreferred: Boolean = false): Admission = synchronized(lock) {
        require(bytes > 0L)
        val resident = inventoryBytes()
        require(resident >= 0L) { "Storage inventory must not be negative." }
        val outstanding = reservations.values.fold(0L) { total, next -> saturatingAdd(total, next) }
        val decision = StorageBudgetPolicy.evaluate(saturatingAdd(resident, outstanding), bytes)
        if (decision == StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD ||
            (decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION && !confirmedOverPreferred)) {
            return@synchronized Admission.Rejected(decision)
        }
        check(nextReservation < Long.MAX_VALUE) { "Storage reservation identifier space exhausted." }
        val id = ++nextReservation
        reservations[id] = bytes
        Admission.Granted(Reservation { synchronized(lock) { reservations.remove(id); Unit } })
    }

    /** Returns null while eviction has exclusive ownership of this exact resource key. */
    fun acquireReader(resourceKey: String): Lease? = synchronized(lock) {
        require(resourceKey.isNotBlank())
        if (resourceKey in evictions) return@synchronized null
        readers[resourceKey] = (readers[resourceKey] ?: 0) + 1
        var released = false
        Lease {
            synchronized(lock) {
                if (!released) {
                    released = true
                    val count = checkNotNull(readers[resourceKey])
                    if (count == 1) readers.remove(resourceKey) else readers[resourceKey] = count - 1
                }
            }
        }
    }

    /**
     * Claim exclusive eviction before touching the file. Evidence must be freshly verified
     * by the caller; this class does not verify remote state or make deletion crash-safe.
     */
    fun acquireEviction(resourceKey: String, evidence: EvictionEvidence): Lease? = synchronized(lock) {
        require(resourceKey.isNotBlank())
        if (!evidence.verifiedRecoverableCopy || evidence.hasUnsyncedChanges || evidence.pinned ||
            (readers[resourceKey] ?: 0) != 0 || resourceKey in evictions) return@synchronized null
        evictions.add(resourceKey)
        var released = false
        Lease {
            synchronized(lock) {
                if (!released) {
                    released = true
                    evictions.remove(resourceKey)
                }
            }
        }
    }

    /**
     * Exclusive lease for destructive removal. Unlike eviction there is no
     * recoverable copy to verify, so this only refuses while a reader, an
     * outstanding checkpoint write or another removal still holds the key.
     */
    fun acquireRemoval(resourceKey: String): Lease? = synchronized(lock) {
        require(resourceKey.isNotBlank())
        if ((readers[resourceKey] ?: 0) != 0 || resourceKey in evictions) return@synchronized null
        evictions.add(resourceKey)
        var released = false
        Lease {
            synchronized(lock) {
                if (!released) {
                    released = true
                    evictions.remove(resourceKey)
                }
            }
        }
    }

    private fun saturatingAdd(a: Long, b: Long): Long =
        if (Long.MAX_VALUE - a < b) Long.MAX_VALUE else a + b
}
