package com.crimsonlibrary.app

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Simulates persisted crash snapshots. It does not kill the process or exercise a SAF provider. */
@RunWith(AndroidJUnit4::class)
class RecoveryStressTest {
    private lateinit var db: LibraryDatabase
    private lateinit var root: File
    private lateinit var importer: LocalImporter
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    @Before fun setup() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(app, LibraryDatabase::class.java).build()
        val base = File(app.cacheDir, "stress-${UUID.randomUUID()}").apply { mkdirs() }
        val wrapped = object : ContextWrapper(app) { override fun getFilesDir() = base }
        root = File(base, "originals").apply { mkdirs() }
        importer = LocalImporter(wrapped, db.library())
    }
    @After fun close() { db.close() }
    private fun pending() = PendingImport(UUID.randomUUID().toString(), "Test", "TXT", 3, hash, sourceVerified = true)

    @Test fun unjournaledPartialIsReportedAndPreservedAcrossRecoveryRuns() = runBlocking {
        val p = pending()
        val file = File(root, ".${p.id}.partial").apply { writeText("ab") }
        repeat(3) {
            assertTrue(importer.recover().any { it.contains("incomplete") })
            assertEquals(0, db.library().countBook(p.id))
            assertEquals("ab", file.readText())
        }
    }
    @Test fun staleJournalAfterCommittedInsertIsFinalizedWithoutRemovingFile() = runBlocking {
        val p = pending()
        val file = File(root, p.id).apply { writeText("abc") }
        db.library().add(Book(p.id, p.title, "Unknown"), BookFile("file", p.id, p.format, p.id, 3, hash))
        ImportJournal.write(root, p)
        repeat(3) { assertTrue(importer.recover().isEmpty()) }
        assertEquals(1, db.library().countBook(p.id))
        assertEquals("abc", file.readText())
        assertFalse(ImportJournal.path(root, p.id).exists())
    }
    @Test fun duplicateJournalIsRetainedAndDoesNotAddAnotherBook() = runBlocking {
        val existing = pending(); val duplicate = pending()
        File(root, existing.id).writeText("abc")
        db.library().add(Book(existing.id, "Existing", "Unknown"), BookFile("file", existing.id, "TXT", existing.id, 3, hash))
        val copy = File(root, duplicate.id).apply { writeText("abc") }
        ImportJournal.write(root, duplicate)
        repeat(3) {
            assertTrue(importer.recover().any { it.contains("duplicate") })
            assertEquals(0, db.library().countBook(duplicate.id))
            assertEquals("abc", copy.readText())
            assertTrue(ImportJournal.path(root, duplicate.id).exists())
        }
    }
    @Test fun auditReportsMissingAndModifiedFilesWithoutDeletingEitherRecord() = runBlocking {
        val a = pending(); val b = pending()
        val changed = File(root, b.id).apply { writeText("abd") }
        db.library().add(Book(a.id, "Missing", "Unknown"), BookFile("fa", a.id, "TXT", a.id, 3, hash))
        db.library().add(Book(b.id, "Changed", "Unknown"), BookFile("fb", b.id, "TXT", b.id, 3, "a".repeat(64)))
        assertEquals(setOf(a.id, b.id), importer.auditFiles())
        assertEquals("abd", changed.readText())
        assertEquals(1, db.library().countBook(a.id))
        assertEquals(1, db.library().countBook(b.id))
    }
    @Test fun rapidOutOfOrderWritesRetainHighestCommittedRevision() = runBlocking {
        val p = pending(); val dao = db.library()
        dao.add(Book(p.id, "Test", "Unknown"), BookFile("f", p.id, "TXT", p.id, 3, hash))
        for (revision in 100 downTo 1) dao.savePosition(p.id, revision, 1, revision.toLong())
        assertEquals(100, dao.getBook(p.id)!!.position)
        assertEquals(100L, dao.getBook(p.id)!!.positionRevision)
    }
    @Test fun legacyUnverifiedJournalIsRetainedAndNeverImported() = runBlocking {
        val p = pending().copy(sourceVerified = false)
        val file = File(root, p.id).apply { writeText("abc") }
        ImportJournal.write(root, p)
        repeat(2) {
            assertTrue(importer.recover().any { it.contains("unverified legacy") })
            assertEquals(0, db.library().countBook(p.id))
            assertEquals("abc", file.readText())
            assertTrue(ImportJournal.path(root, p.id).exists())
        }
    }
}
