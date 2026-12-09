package com.crimsonlibrary.app.storage

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlinx.coroutines.runBlocking

@RunWith(AndroidJUnit4::class)
class OffloadJournalTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun interruptedOperationsAreReportedWithoutDeletingAnything() {
        val original = File(temp.root, "originals/a.pdf")
        original.parentFile!!.mkdirs(); original.writeText("user bytes")
        val marker = OffloadJournal.begin(temp.root, "book", "a.pdf", "a".repeat(64), "remote")
        assertTrue(OffloadJournal.inspect(temp.root).single().contains("retained"))
        assertEquals("user bytes", original.readText())
        assertTrue(marker.exists())
        original.delete()
        assertTrue(OffloadJournal.inspect(temp.root).single().contains("absent"))
        assertTrue(marker.exists())
    }

    @Test fun recoveryClearsOnlyMarkersWithMatchingRetainedOriginal() = runBlocking {
        val original = File(temp.root, "originals/a.pdf")
        original.parentFile!!.mkdirs(); original.writeText("user bytes")
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(original.readBytes()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val matched = OffloadJournal.begin(temp.root, "book", "a.pdf", hash, "remote")
        val unmatched = OffloadJournal.begin(temp.root, "book2", "a.pdf", "b".repeat(64), "remote")
        assertEquals(1, OffloadJournal.recoverRetained(temp.root))
        assertFalse(matched.exists()); assertTrue(unmatched.exists()); assertEquals("user bytes", original.readText())
        original.delete()
        assertEquals(0, OffloadJournal.recoverRetained(temp.root)); assertTrue(unmatched.exists())
    }

    @Test fun retainedOriginalMarkerWaitsForCatalogueReconciliation() = runBlocking {
        val original = File(temp.root, "originals/a.pdf")
        original.parentFile!!.mkdirs(); original.writeText("retained original")
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(original.readBytes())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val marker = OffloadJournal.begin(temp.root, "book", "a.pdf", hash, "remote")
        assertEquals(0, OffloadJournal.recoverRetained(temp.root) { false })
        assertTrue("Marker must survive until the catalogue path is reconciled", marker.exists())
        assertEquals(1, OffloadJournal.recoverRetained(temp.root) { entry ->
            entry.bookId == "book" && entry.relativePath == "a.pdf" && entry.sha256 == hash
        })
        assertFalse(marker.exists())
    }

    @Test fun completedOffloadCleanupRequiresVerifiedCatalogueAndCloudCopy() = runBlocking {
        val original = File(temp.root, "originals/a.pdf")
        original.parentFile!!.mkdirs(); original.writeText("original removed after verified backup")
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(original.readBytes())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val marker = OffloadJournal.begin(temp.root, "book", "a.pdf", hash, "remote")
        assertTrue(original.delete())
        assertEquals(0, OffloadJournal.recoverCompleted(temp.root) { false })
        assertTrue("Unverified cloud state must retain the journal", marker.exists())
        assertEquals(1, OffloadJournal.recoverCompleted(temp.root) { entry ->
            entry.bookId == "book" && entry.remoteObjectId == "remote" && entry.sha256 == hash
        })
        assertFalse(marker.exists())
    }

    @Test fun rejectsUnsafePaths() {
        assertThrows(IllegalArgumentException::class.java) {
            OffloadJournal.begin(temp.root, "book", "../outside", "a".repeat(64), "remote")
        }
    }
}
