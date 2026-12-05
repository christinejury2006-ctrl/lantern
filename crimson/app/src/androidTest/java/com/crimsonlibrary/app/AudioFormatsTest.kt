package com.crimsonlibrary.app

import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AudioFormatsTest {
    @org.junit.Before fun requireStagedFixtureHarness() {
        org.junit.Assume.assumeTrue("Runs in its dedicated fixture-seeding workflow", InstrumentationRegistry.getArguments().getString("broadFoundation") != "true")
    }
    @Test fun actualLocalPlayback() {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext
        assertNoInternetNetwork(app)
        val name = requireNotNull(InstrumentationRegistry.getArguments().getString("audioFixture"))
        require(name in listOf("format.mp3", "format.m4a", "format.m4b", "format.aac", "format.flac", "format.ogg"))
        val source = File(app.cacheDir,name); assertTrue("Missing fixture $name", source.isFile)
        val dao = LibraryDatabase.get(app).library()
        val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/$name")) }
        assertTrue(result,result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "format" } }
        var client: AudioClient? = null
        try {
            assertTrue(source.delete())
            inst.runOnMainSync { client = AudioClient(app) }
            fun waitFor(timeout: Long, condition: () -> Boolean) {
                val end = SystemClock.uptimeMillis() + timeout
                while (SystemClock.uptimeMillis() < end) { var ok = false; inst.runOnMainSync { ok = condition() }; if (ok) return; SystemClock.sleep(100) }
                fail("Timed out for $name: ${client?.error}")
            }
            waitFor(15000) { client!!.controller != null }
            inst.runOnMainSync { client!!.open(book) }
            waitFor(30000) { client!!.playing && client!!.position > 2000 && client!!.error == null }
            var error: String? = null; inst.runOnMainSync { error = client!!.error }; assertNull(error)
        } finally {
            inst.runOnMainSync { client?.controller?.pause(); client?.close() }
            app.stopService(android.content.Intent(app,AudioPlaybackService::class.java))
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?",arrayOf(book.id))
            File(app.filesDir,"originals/${book.relativePath}").delete(); source.delete()
            app.getSharedPreferences("audio-session",0).edit().clear().commit()
        }
    }
}
