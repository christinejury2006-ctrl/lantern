package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class StorageInventoryTest {
    @Test fun countsOriginalsStagesCoversOtherAndCachesWithoutChangingThem() {
        val root = Files.createTempDirectory("inventory").toFile()
        try {
            val files = root.resolve("files").apply { mkdirs() }
            val cache = root.resolve("cache").apply { mkdirs() }
            files.resolve("originals").mkdirs(); files.resolve("covers").mkdirs()
            files.resolve("originals/book").writeBytes(ByteArray(12))
            files.resolve("originals/.partial").writeBytes(ByteArray(3))
            files.resolve("covers/cover").writeBytes(ByteArray(4))
            files.resolve("journal").writeBytes(ByteArray(5))
            cache.resolve("audio").mkdirs(); cache.resolve("audio/track").writeBytes(ByteArray(6))
            val result = StorageInventory.scan(files, cache)
            assertEquals(15, result.originals); assertEquals(4, result.covers)
            assertEquals(5, result.otherFiles); assertEquals(6, result.cache); assertFalse(result.incomplete)
            assertEquals(25L, StorageInventory.managedPayloadBytes(result))
            assertTrue(files.resolve("originals/.partial").isFile)
        } finally { root.deleteRecursively() }
    }
    @Test fun reportsTruncatedScanRatherThanPresentingCompleteTotals() {
        val root = Files.createTempDirectory("inventory-limit").toFile()
        try {
            val files = root.resolve("files").apply { mkdirs() }; val cache = root.resolve("cache").apply { mkdirs() }
            files.resolve("originals").mkdirs(); files.resolve("originals/book").writeText("book")
            assertTrue(StorageInventory.scan(files, cache, maxEntries = 1).incomplete)
            assertEquals(Long.MAX_VALUE, StorageInventory.managedPayloadBytes(StorageInventory.scan(files, cache, maxEntries = 1)))
        } finally { root.deleteRecursively() }
    }
    @Test fun stopsAtTimeBudgetAndMarksSnapshotIncomplete() {
        val root = Files.createTempDirectory("inventory-time").toFile()
        try {
            val files = root.resolve("files").apply { mkdirs() }
            val cache = root.resolve("cache").apply { mkdirs() }
            val originals = files.resolve("originals").apply { mkdirs() }
            repeat(2_000) { index -> originals.resolve("book-$index").writeText("payload-$index") }
            val result = StorageInventory.scan(files, cache, maxEntries = 10_000, maxDurationMs = 1)
            assertTrue("A time-bounded scan must disclose partial totals", result.incomplete)
        } finally { root.deleteRecursively() }
    }
    @Test fun abandonsWorkWhenTheCallingThreadIsInterrupted() {
        val root = Files.createTempDirectory("inventory-interrupt").toFile()
        try {
            val files = root.resolve("files").apply { mkdirs() }
            val cache = root.resolve("cache").apply { mkdirs() }
            val originals = files.resolve("originals").apply { mkdirs() }
            repeat(200) { index -> originals.resolve("book-$index").writeText("payload-$index") }
            var result: StorageInventory.Snapshot? = null
            val worker = Thread {
                // The dialog cancels its worker when the UI gives up waiting.
                Thread.currentThread().interrupt()
                result = StorageInventory.scan(files, cache, maxEntries = 10_000, maxDurationMs = 1_000)
            }
            worker.start(); worker.join(5_000)
            assertFalse("An interrupted scan must stop promptly", worker.isAlive)
            val snapshot = result
            assertNotNull("Interrupted scan must still return a snapshot", snapshot)
            assertTrue("An abandoned scan must not present complete totals", snapshot!!.incomplete)
        } finally { root.deleteRecursively() }
    }
    @Test fun neverFollowsSymbolicLinks() {
        val root = Files.createTempDirectory("inventory-link").toFile()
        try {
            val files = root.resolve("files").apply { mkdirs() }; val cache = root.resolve("cache").apply { mkdirs() }
            val outside = root.resolve("outside").apply { writeBytes(ByteArray(128)) }
            Files.createSymbolicLink(files.resolve("escape").toPath(), outside.toPath())
            val result = StorageInventory.scan(files, cache)
            assertEquals(0, result.otherFiles); assertTrue(result.incomplete); assertEquals(128, outside.length())
        } finally { root.deleteRecursively() }
    }
}
