package com.crimsonlibrary.app.storage

import kotlinx.coroutines.sync.Mutex

/**
 * Process-wide exclusion for operations whose budget check must remain valid until their
 * own file writes finish. This is intentionally conservative: participating operations
 * serialize instead of reserving parallel byte ranges. It is not yet an eviction policy,
 * an active-reader lease, or a cross-process lock.
 */
internal object StorageMutationGate {
    val mutex = Mutex()
}
