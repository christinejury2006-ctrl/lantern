package com.crimsonlibrary.app

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EpubIdentityRotationTest {
    private fun hash(file: File): String = MessageDigest.getInstance("SHA-256")
        .digest(file.readBytes()).joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun changedOriginalMustNotApplyOrReplaceSavedLocator() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val id = UUID.randomUUID().toString()
        val file = File(app.filesDir, "originals/$id.epub").apply { parentFile!!.mkdirs() }
        EpubReaderJourneyTest().fixture(file, "Changed original", true, false)
        file.appendBytes(byteArrayOf(0x41)) // Trailing bytes leave the ZIP readable.
        val db = LibraryDatabase.get(app); val dao = db.library()
        dao.add(Book(id, "Changed original", "Author"), BookFile(UUID.randomUUID().toString(), id, "EPUB", "$id.epub", file.length(), hash(file)))
        val device = UiDevice.getInstance(inst)
        val intent = Intent(app, ReadiumReaderActivity::class.java).putExtra("bookId", id)
        try {
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                assertTrue("Original passage did not render", device.wait(Until.hasObject(By.textContains("first story opens")), 30000))
                assertTrue("Original position was not acknowledged", device.wait(Until.hasObject(By.textContains("Position saved")), 30000))
            }
            val saved = dao.getBook(id)!!.epubLocator
            assertNotNull("No saved locator", saved)
            java.io.RandomAccessFile(file, "rw").use { it.seek(it.length() - 1); it.write(0x42) } // Same size, different SHA-256.
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                assertTrue("Changed original was not reported", device.wait(Until.hasObject(By.textContains("EPUB file changed")), 12000))
                assertTrue("Source change quality not exposed", device.hasObject(By.textContains("SOURCE_CHANGED")))
                assertEquals("Changed original must not replace the old locator", saved, dao.getBook(id)!!.epubLocator)
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
            file.delete()
        }
    }

    @Test fun acknowledgedPassageSurvivesRealOrientationChanges() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext
        val id = UUID.randomUUID().toString()
        val file = File(app.filesDir, "originals/$id.epub").apply { parentFile!!.mkdirs() }
        EpubReaderJourneyTest().fixture(file, "Orientation fixture", true, false)
        val db = LibraryDatabase.get(app); val dao = db.library()
        dao.add(Book(id, "Orientation fixture", "Author"), BookFile(UUID.randomUUID().toString(), id, "EPUB", "$id.epub", file.length(), hash(file)))
        val device = UiDevice.getInstance(inst)
        try {
            ActivityScenario.launch<ReadiumReaderActivity>(Intent(app, ReadiumReaderActivity::class.java).putExtra("bookId", id)).use { scenario ->
                fun setOrientation(requested: Int, expected: Int) {
                    scenario.onActivity { it.requestedOrientation = requested }
                    val deadline = android.os.SystemClock.uptimeMillis() + 20000
                    var actual = 0
                    while (android.os.SystemClock.uptimeMillis() < deadline) {
                        scenario.onActivity { actual = it.resources.configuration.orientation }
                        if (actual == expected) return
                        android.os.SystemClock.sleep(100)
                    }
                    fail("Requested orientation $expected but configuration remained $actual")
                }
                setOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, android.content.res.Configuration.ORIENTATION_PORTRAIT)
                assertTrue(device.wait(Until.hasObject(By.textContains("first story opens")), 30000))
                // The checkpoint is written asynchronously; when it does not land the
                // reader shows a specific failure message, so report what it said.
                if (!device.wait(Until.hasObject(By.textContains("Position saved")), 30000)) {
                    val texts = device.findObjects(By.clazz("android.widget.TextView")).mapNotNull { it.text }
                    fail("Reader never acknowledged the position checkpoint; texts=$texts")
                }
                val locator = JSONObject(dao.getBook(id)!!.epubLocator!!)
                val quote = locator.getJSONObject("text").getString("highlight")
                val selector = locator.getJSONObject("locations").getString("cssSelector")
                assertTrue("Seed quote not visible", ReadiumTestProbe.waitForQuote(inst, quote, selector))
                setOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, android.content.res.Configuration.ORIENTATION_LANDSCAPE)
                assertTrue("Passage lost in landscape", ReadiumTestProbe.waitForQuote(inst, quote, selector))
                setOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, android.content.res.Configuration.ORIENTATION_PORTRAIT)
                assertTrue("Passage lost returning to portrait", ReadiumTestProbe.waitForQuote(inst, quote, selector))
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
            file.delete()
        }
    }

    @Test fun acknowledgedVisiblePassageSurvivesActivityRecreation() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext
        val id = UUID.randomUUID().toString()
        val file = File(app.filesDir, "originals/$id.epub").apply { parentFile!!.mkdirs() }
        EpubReaderJourneyTest().fixture(file, "Rotation fixture", true, false)
        val db = LibraryDatabase.get(app); val dao = db.library()
        dao.add(Book(id, "Rotation fixture", "Author"), BookFile(UUID.randomUUID().toString(), id, "EPUB", "$id.epub", file.length(), hash(file)))
        val device = UiDevice.getInstance(inst)
        try {
            ActivityScenario.launch<ReadiumReaderActivity>(Intent(app, ReadiumReaderActivity::class.java).putExtra("bookId", id)).use { scenario ->
                assertTrue(device.wait(Until.hasObject(By.textContains("first story opens")), 30000))
                // The checkpoint is written asynchronously; when it does not land the
                // reader shows a specific failure message, so report what it said.
                if (!device.wait(Until.hasObject(By.textContains("Position saved")), 30000)) {
                    val texts = device.findObjects(By.clazz("android.widget.TextView")).mapNotNull { it.text }
                    fail("Reader never acknowledged the position checkpoint; texts=$texts")
                }
                val locator = JSONObject(dao.getBook(id)!!.epubLocator!!)
                val quote = locator.getJSONObject("text").getString("highlight")
                val selector = locator.getJSONObject("locations").getString("cssSelector")
                assertTrue("Seed quote is not visible", ReadiumTestProbe.waitForQuote(inst, quote, selector))
                scenario.recreate()
                assertTrue("Acknowledged quote lost after recreation", ReadiumTestProbe.waitForQuote(inst, quote, selector))
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
            file.delete()
        }
    }
}
