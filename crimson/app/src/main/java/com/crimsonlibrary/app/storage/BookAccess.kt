package com.crimsonlibrary.app.storage

import android.content.Context

/** In-process leases are held across reader handoff and outstanding checkpoint writes. */
internal object BookAccess {
    private fun key(bookId: String): String {
        require(bookId.isNotBlank())
        return "book:$bookId"
    }

    fun read(context: Context, bookId: String): StorageCoordinator.Lease? =
        StorageMutationGate.coordinator(context.filesDir, context.cacheDir).acquireReader(key(bookId))

    fun offload(context: Context, bookId: String): StorageCoordinator.Lease? =
        StorageMutationGate.coordinator(context.filesDir, context.cacheDir).acquireEviction(
            key(bookId), StorageCoordinator.EvictionEvidence(verifiedRecoverableCopy = true, hasUnsyncedChanges = false, pinned = false)
        )

    /** Exclusive lease for permanent deletion; refuses while the book is open or saving. */
    fun purge(context: Context, bookId: String): StorageCoordinator.Lease? =
        StorageMutationGate.coordinator(context.filesDir, context.cacheDir).acquireRemoval(key(bookId))
}

/** For work that may outlive its UI coroutine while a blocking decoder is running. */
internal inline fun <T> withBookReadLease(context: Context, bookId: String, block: () -> T): T {
    val lease = BookAccess.read(context, bookId) ?: error("This book is being offloaded.")
    try { return block() } finally { lease.close() }
}
