package com.crimsonlibrary.app

import java.io.File
import java.nio.file.Files

/** Read-only snapshot of app-owned files; not a quota, reservation or an eviction policy. */
object StorageInventory {
    data class Snapshot(val originals: Long, val covers: Long, val otherFiles: Long, val cache: Long, val incomplete: Boolean)

    /** Budget checks fail closed when a bounded scan is partial. */
    fun managedPayloadBytes(snapshot: Snapshot): Long {
        if (snapshot.incomplete) return Long.MAX_VALUE
        var total = 0L
        for (size in longArrayOf(snapshot.originals, snapshot.covers, snapshot.cache)) {
            if (size < 0L || Long.MAX_VALUE - total < size) return Long.MAX_VALUE
            total += size
        }
        return total
    }

    /**
     * A diagnostic scan must never monopolize the IO dispatcher on a device with a huge cache.
     * Return a clearly marked partial snapshot when either bound is reached.
     */
    fun scan(
        filesDir: File,
        cacheDir: File,
        maxEntries: Int = 100_000,
        maxDepth: Int = 64,
        maxDurationMs: Long = 3_000
    ): Snapshot {
        require(maxEntries > 0 && maxDepth >= 0 && maxDurationMs in 1..60_000)
        val totals = LongArray(4)
        var remaining = maxEntries
        var incomplete = false
        val startedAt = System.nanoTime()
        val budgetNanos = maxDurationMs * 1_000_000L
        fun budgetExpired() = System.nanoTime() - startedAt >= budgetNanos

        fun visit(file: File, category: Int, depth: Int) {
            // Abandon work promptly when the caller stops waiting for this scan.
            if (Thread.currentThread().isInterrupted || remaining <= 0 || depth > maxDepth || budgetExpired()) {
                incomplete = true
                return
            }
            remaining--
            try {
                // Never follow a link outside an app-owned tree or count its target twice.
                if (Files.isSymbolicLink(file.toPath())) { incomplete = true; return }
                if (file.isDirectory) {
                    // Iterate lazily. File.listFiles() materializes an entire directory before
                    // the entry/time budget can run, which can leave the inventory dialog stuck
                    // on devices with very large cache directories.
                    Files.newDirectoryStream(file.toPath()).use { entries ->
                        for (entry in entries) {
                            if (remaining <= 0 || budgetExpired()) { incomplete = true; break }
                            visit(entry.toFile(), category, depth + 1)
                        }
                    }
                } else if (file.isFile) {
                    val length = file.length().coerceAtLeast(0)
                    if (Long.MAX_VALUE - totals[category] < length) {
                        totals[category] = Long.MAX_VALUE
                        incomplete = true
                    } else totals[category] += length
                } else if (file.exists()) incomplete = true
            } catch (_: Exception) {
                incomplete = true
            }
        }

        // Count direct files and unrecognized directories as other app files.
        try {
            Files.newDirectoryStream(filesDir.toPath()).use { children ->
                for (entry in children) {
                    if (remaining <= 0 || budgetExpired()) { incomplete = true; break }
                    val child = entry.toFile()
                    val category = when (child.name) { "originals" -> 0; "covers" -> 1; else -> 2 }
                    visit(child, category, 0)
                }
            }
        } catch (_: Exception) {
            incomplete = true
        }
        if (budgetExpired()) incomplete = true else visit(cacheDir, 3, 0)
        return Snapshot(totals[0], totals[1], totals[2], totals[3], incomplete)
    }
}
