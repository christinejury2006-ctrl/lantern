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
        file.appendBytes(byteArrayOf(0x41))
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
            java.io.RandomAccessFile(file, "rw").use { it.seek(it.length() - 1); it.write(0x42) }
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                assertTrue("Changed original was not reported", device.wait(Until.hasObject(By.textContains("EPUB file changed")), 12000))
                assertEquals("Changed original must not replace the old locator", saved, dao.getBook(id)!!.epubLocator)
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
                assertTrue(device.wait(Until.hasObject(By.textContains("Position saved")), 30000))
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

    @Test fun acknowledgedPassageRemainsVisibleAcrossRealOrientationChanges() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext
        val id = UUID.randomUUID().toString()
        val file = File(app.filesDir, "originals/$id.epub").apply { parentFile!!.mkdirs() }
        EpubReaderJourneyTest().fixture(file, "Orientation fixture", true, false)
        val db = LibraryDatabase.get(app); val dao = db.library()
        dao.add(Book(id, "Orientation fixture", "Author"), BookFile(UUID.randomUUID().toString(), id, "EPUB", "$id.epub", file.length(), hash(file)))
        val device = UiDevice.getInstance(inst)
        try {
            ActivityScenario.launch<ReadiumReaderActivity>(Intent(app, ReadiumReaderActivity::class.java).putExtra("bookId", id)).use {
                assertTrue("Initial passage did not render", device.wait(Until.hasObject(By.textContains("first story opens")), 30000))
                assertTrue("Initial position was not acknowledged", device.wait(Until.hasObject(By.textContains("Position saved")), 30000))
                val raw = dao.getBook(id)!!.epubLocator!!
                val locator = JSONObject(raw)
                val quote = locator.getJSONObject("text").getString("highlight")
                val selector = locator.getJSONObject("locations").getString("cssSelector")
                assertTrue("Seed passage was not visible", ReadiumTestProbe.waitForQuote(inst, quote, selector))

                device.setOrientationLeft()
                assertTrue("Passage was lost after landscape rotation", ReadiumTestProbe.waitForQuote(inst, quote, selector))
                device.setOrientationNatural()
                assertTrue("Passage was lost after portrait rotation", ReadiumTestProbe.waitForQuote(inst, quote, selector))
                assertEquals("Rotation must not corrupt the acknowledged locator", raw, dao.getBook(id)!!.epubLocator)
            }
        } finally {
            runCatching { device.setOrientationNatural() }
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
            file.delete()
        }
    }
}
