package com.crimsonlibrary.app.storage

import kotlinx.coroutines.sync.Mutex
import java.io.File

/**
 * Process-wide exclusion for operations whose budget check must remain valid until their
 * own file writes finish. This is intentionally conservative: participating operations
 * serialize instead of reserving parallel byte ranges. It is not yet an eviction policy,
 * an active-reader lease, or a cross-process lock.
 */
internal object StorageMutationGate {
    val mutex = Mutex()

    // One coordinator for this app process and storage namespace. Its inventory counts
    // in-flight stage files too; their full reservations are conservatively counted twice.
    private var configuredRoots: Pair<String, String>? = null
    private var sharedCoordinator: StorageCoordinator? = null

    fun coordinator(filesDir: File, cacheDir: File): StorageCoordinator = synchronized(this) {
        val roots = filesDir.canonicalPath to cacheDir.canonicalPath
        check(configuredRoots == null || configuredRoots == roots) { "Storage coordinator root mismatch." }
        sharedCoordinator ?: StorageCoordinator {
            sequenceOf(File(filesDir, "originals"), File(filesDir, "covers"), cacheDir)
                .flatMap { it.walkTopDown().asSequence() }
                .filter { it.isFile }
                .fold(0L) { total, file ->
                    val size = file.length()
                    if (Long.MAX_VALUE - total < size) Long.MAX_VALUE else total + size
                }
        }.also { configuredRoots = roots; sharedCoordinator = it }
    }
}
