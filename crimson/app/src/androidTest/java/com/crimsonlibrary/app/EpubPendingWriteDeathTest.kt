package com.crimsonlibrary.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Driven by two instrumentation processes with a real force-stop between them. */
@RunWith(AndroidJUnit4::class)
class EpubPendingWriteDeathTest {
    private val id = "pending-write-death-fixture"
    @Test fun seedBlockedWrite() {
        val args = InstrumentationRegistry.getArguments()
        if (args.getString("pendingWritePhase") != "seed") return
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val db = LibraryDatabase.get(app); val dao = db.library()
        val marker = File(app.filesDir, "pending-write-blocked.marker")
        val trace = File(app.filesDir, "pending-write-stage.txt")
        fun stage(value: String) { trace.writeText(value) }
        stage("started")
        marker.delete()
        File(app.filesDir, "pending-write-completed.marker").delete()
        db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
        stage("deleted-old-fixture")
        runBlocking {
            dao.add(Book(id, "Pending write", "Author"), BookFile(id, id, "EPUB", id, 1, id))
            stage("book-inserted")
            assertEquals(1, dao.saveEpubLocator(id, "acknowledged", 10, 1, 1))
        }
        stage("initial-commit-complete")
        val locked = CountDownLatch(1); val release = CountDownLatch(1); val writeStarted = CountDownLatch(1)
        thread(name = "hold-room-transaction") {
            db.runInTransaction { locked.countDown(); release.await(90, TimeUnit.SECONDS) }
        }
        assertTrue("Could not hold Room transaction", locked.await(15, TimeUnit.SECONDS))
        stage("transaction-locked")
        thread(name = "pending-position-write") {
            runBlocking { writeStarted.countDown(); dao.saveEpubLocator(id, "unacknowledged", 90, 2, 2) }
            File(app.filesDir, "pending-write-completed.marker").writeText("unexpected completion")
        }
        assertTrue(writeStarted.await(10, TimeUnit.SECONDS))
        stage("write-requested")
        File(app.filesDir, "pending-write-seed-pid.txt").writeText(android.os.Process.myPid().toString())
        marker.writeText("transaction held; newer write requested, not acknowledged")
        // The shell force-stops this process. Timing out is failure, not an acknowledgement.
        assertTrue("Harness did not force-stop pending writer", release.await(90, TimeUnit.SECONDS))
    }

    @Test fun verifyAcknowledgedPositionAfterDeath() {
        if (InstrumentationRegistry.getArguments().getString("pendingWritePhase") != "verify") return
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val db = LibraryDatabase.get(app)
        try {
            val seedPid = File(app.filesDir, "pending-write-seed-pid.txt").readText().trim().toInt()
            assertNotEquals("Verification must run in a new app process", seedPid, android.os.Process.myPid())
            val book = runBlocking { db.library().getBook(id) }!!
            assertEquals("acknowledged", book.epubLocator)
            assertEquals(1L, book.positionRevision)
            assertFalse("Blocked write must not have completed before force-stop", File(app.filesDir, "pending-write-completed.marker").exists())
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
            File(app.filesDir, "pending-write-blocked.marker").delete()
            File(app.filesDir, "pending-write-completed.marker").delete()
            File(app.filesDir, "pending-write-seed-pid.txt").delete()
            File(app.filesDir, "pending-write-stage.txt").delete()
        }
    }
}
