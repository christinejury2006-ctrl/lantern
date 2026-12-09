package com.crimsonlibrary.app

import java.io.File
import java.nio.file.Files

/** Read-only snapshot of app-owned files; not a quota, reservation or an eviction policy. */
object StorageInventory {
    data class Snapshot(val originals: Long, val covers: Long, val otherFiles: Long, val cache: Long, val incomplete: Boolean)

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
            if (remaining <= 0 || depth > maxDepth || budgetExpired()) {
                incomplete = true
                return
            }
            remaining--
            try {
                // Never follow a link outside an app-owned tree or count its target twice.
                if (Files.isSymbolicLink(file.toPath())) { incomplete = true; return }
                if (file.isDirectory) {
                    val entries = file.listFiles()
                    if (entries == null) incomplete = true
                    else for (entry in entries) {
                        if (remaining <= 0 || budgetExpired()) { incomplete = true; break }
                        visit(entry, category, depth + 1)
                    }
                } else if (file.isFile) {
                    val length = file.length().coerceAtLeast(0)
                    if (Long.MAX_VALUE - totals[category] < length) {
                        totals[category] = Long.MAX_VALUE
                        incomplete = true
                    } else totals[category] += length
                } else if (file.exists()) incomplete = true
            } catch (_: SecurityException) {
                incomplete = true
            }
        }

        // Count direct files and unrecognized directories as other app files.
        val children = filesDir.listFiles()
        if (children == null) incomplete = true else children.forEach { child ->
            if (remaining <= 0 || budgetExpired()) {
                incomplete = true
                return@forEach
            }
            val category = when (child.name) { "originals" -> 0; "covers" -> 1; else -> 2 }
            visit(child, category, 0)
        }
        if (budgetExpired()) incomplete = true else visit(cacheDir, 3, 0)
        return Snapshot(totals[0], totals[1], totals[2], totals[3], incomplete)
    }
}
