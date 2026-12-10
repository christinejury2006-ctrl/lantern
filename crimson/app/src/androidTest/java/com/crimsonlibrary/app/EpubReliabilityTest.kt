package com.crimsonlibrary.app

import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Tests use independently generated EPUB content and do not mutate an existing original. */
@RunWith(AndroidJUnit4::class)
class EpubReliabilityTest {
    private fun hash(file: File): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(file.readBytes()).joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun delayedOlderDatabaseWriteCannotOverwriteAcknowledgedNewerLocator() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(app, LibraryDatabase::class.java).build()
        try {
            val dao = db.library()
            dao.add(Book("b", "Book", "Author"), BookFile("f", "b", "EPUB", "book.epub", 1, "digest"))
            val release = CompletableDeferred<Unit>()
            val older = async { release.await(); dao.saveEpubLocator("b", "older", 10, 10, 1) }
            assertEquals(1, dao.saveEpubLocator("b", "newer", 80, 20, 2))
            release.complete(Unit)
            assertEquals(0, older.await())
            val saved = dao.getBook("b")!!
            assertEquals("newer", saved.epubLocator)
            assertEquals(2L, saved.positionRevision)
            assertEquals(80, saved.progressPercent)
        } finally { db.close() }
    }

    @Test fun malformedSavedLocatorIsReportedAndPreserved() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val id = UUID.randomUUID().toString()
        val relative = "$id.epub"
        val file = File(app.filesDir, "originals/$relative")
        file.parentFile!!.mkdirs()
        EpubReaderJourneyTest().fixture(file, "Malformed location fixture", true, false)
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val malformed = "{not-a-locator"
        dao.add(Book(id, "Malformed location fixture", "Reader Author", epubLocator = malformed),
BookFile(UUID.randomUUID().toString(), id, "EPUB", relative, file.length(), hash(file)))
        try {
            val intent = Intent(app, ReadiumReaderActivity::class.java).putExtra("bookId", id)
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                val device = UiDevice.getInstance(inst)
                assertTrue("Malformed locator was not reported", device.wait(Until.hasObject(By.textContains("Saved reading location is invalid; it was retained")), 30000))
                assertEquals(malformed, dao.getBook(id)!!.epubLocator)
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
            file.delete()
        }
    }

    @Test fun missingPublicationReportsErrorWithoutDiscardingSavedPosition() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val id = UUID.randomUUID().toString()
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val saved = "saved-location-must-survive"
        dao.add(Book(id, "Missing EPUB fixture", "Reader Author", epubLocator = saved),
            BookFile(UUID.randomUUID().toString(), id, "EPUB", "$id-missing.epub", 1, id))
        try {
            ActivityScenario.launch<ReadiumReaderActivity>(Intent(app, ReadiumReaderActivity::class.java).putExtra("bookId", id)).use {
                val device = UiDevice.getInstance(inst)
                assertTrue("Missing EPUB was not reported", device.wait(Until.hasObject(By.textContains("EPUB file is unavailable")), 30000))
                assertEquals(saved, dao.getBook(id)!!.epubLocator)
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
        }
    }

    @Test fun navigationToAnotherResourceSavesTheVisiblePassage() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val id = UUID.randomUUID().toString()
        val relative = "$id.epub"
        val file = File(app.filesDir, "originals/$relative")
        file.parentFile!!.mkdirs()
        EpubReaderJourneyTest().fixture(file, "Navigation race fixture", true, false)
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        dao.add(Book(id, "Navigation race fixture", "Reader Author"), BookFile(UUID.randomUUID().toString(), id, "EPUB", relative, file.length(), hash(file)))
        try {
            val device = UiDevice.getInstance(inst)
            fun click(label: String) {
                val button = device.wait(Until.findObject(By.text(label)), 15000)
                assertNotNull("Missing control $label", button)
                button.click()
            }
            ActivityScenario.launch<ReadiumReaderActivity>(Intent(app, ReadiumReaderActivity::class.java).putExtra("bookId", id)).use {
                assertTrue(device.wait(Until.hasObject(By.textContains("first story opens")), 30000))
                click("Contents"); click("Second Chapter")
                assertTrue(device.wait(Until.hasObject(By.textContains("second chapter begins")), 30000))
                click("Contents"); click("First Chapter")
                assertTrue(device.wait(Until.hasObject(By.textContains("first story opens")), 30000))
                val deadline = android.os.SystemClock.uptimeMillis() + 30000
                var raw: String? = null
                while (android.os.SystemClock.uptimeMillis() < deadline) {
                    val candidate = dao.getBook(id)?.epubLocator
                    if (candidate != null && runCatching {
                        val json = JSONObject(candidate)
                        json.getString("href").contains("one.xhtml") && json.getJSONObject("text").getString("highlight").isNotBlank()
                    }.getOrDefault(false)) { raw = candidate; break }
                    kotlinx.coroutines.delay(100)
                }
                assertNotNull("Final resource was not saved", raw)
                val locator = JSONObject(raw!!)
                assertTrue("Saved quote is not visible in the final resource", ReadiumTestProbe.waitForQuote(inst,
                    locator.getJSONObject("text").getString("highlight"), locator.getJSONObject("locations").getString("cssSelector")))
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
            file.delete()
        }
    }
}
