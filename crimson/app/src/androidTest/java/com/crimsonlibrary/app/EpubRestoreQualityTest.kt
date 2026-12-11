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
class EpubRestoreQualityTest {
    @Test fun missingSavedResourceIsUnavailableAndRetained() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext
        val id = UUID.randomUUID().toString()
        val file = File(app.filesDir, "originals/$id.epub").apply { parentFile!!.mkdirs() }
        EpubReaderJourneyTest().fixture(file, "Restore quality", true, false)
        val hash = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it.toInt() and 255) }
        val db = LibraryDatabase.get(app); val dao = db.library(); val device = UiDevice.getInstance(inst)
        dao.add(Book(id, "Restore quality", "Author"), BookFile(UUID.randomUUID().toString(), id, "EPUB", "$id.epub", file.length(), hash))
        val intent = Intent(app, ReadiumReaderActivity::class.java).putExtra("bookId", id)
        try {
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                if (!device.wait(Until.hasObject(By.textContains("Position saved")), 60000)) {
                    val texts = device.findObjects(By.clazz("android.widget.TextView")).map { it.text }
                    fail("Reader never acknowledged the position checkpoint; texts=$texts")
                }
            }
            val before = dao.getBook(id)!!
            val missing = JSONObject(before.epubLocator!!).put("href", "OEBPS/no-such-resource.xhtml").toString()
            assertEquals(1, dao.saveEpubLocator(id, missing, 50, System.currentTimeMillis(), PositionClock.next(before.positionRevision)))
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                assertTrue("Missing resource must be reported unavailable", device.wait(Until.hasObject(By.textContains("UNAVAILABLE: Saved resource is missing")), 15000))
                assertEquals("Missing-resource locator must be preserved", missing, dao.getBook(id)!!.epubLocator)
            }
            val approximate = JSONObject(before.epubLocator!!).apply { remove("text") }.toString()
            val latest = dao.getBook(id)!!
            assertEquals(1, dao.saveEpubLocator(id, approximate, 10, System.currentTimeMillis(), PositionClock.next(latest.positionRevision)))
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                assertTrue("Quote-free saved locator must be reported approximate", device.wait(Until.hasObject(By.textContains("APPROXIMATE: Saved resource")), 30000))
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
            file.delete()
        }
    }
}
