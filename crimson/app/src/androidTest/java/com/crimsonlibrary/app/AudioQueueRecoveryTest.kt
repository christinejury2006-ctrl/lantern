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
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@androidx.media3.common.util.UnstableApi
@RunWith(AndroidJUnit4::class)
class AudioQueueRecoveryTest {
    @org.junit.Before fun requireRecoveryHarness() {
        org.junit.Assume.assumeTrue("Requires staged process recovery harness", InstrumentationRegistry.getArguments().getString("queueRecovery") == "true")
    }
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext
    private val dao = LibraryDatabase.get(app).library()
    private fun waitFor(test: () -> Boolean) = waitFor(test) { "" }

    private fun waitFor(test: () -> Boolean, diagnostic: () -> String) {
        val end = SystemClock.uptimeMillis() + 30000
        while (SystemClock.uptimeMillis() < end) { var ok = false; inst.runOnMainSync { ok = test() }; if (ok) return; SystemClock.sleep(100) }
        fail("Queue recovery timed out: ${diagnostic()}")
    }
    private fun bundle(name: String) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            fun i(v: Int) { repeat(4) { out.writeByte(v shr (it*8)) } }
            fun s(v: Int) { out.writeByte(v); out.writeByte(v shr 8) }
            val rate = 16000; val size = rate * 20 * 2
            out.writeBytes("RIFF"); i(size+36); out.writeBytes("WAVEfmt "); i(16); s(1); s(1); i(rate); i(rate*2); s(2); s(16); out.writeBytes("data"); i(size)
            val frequency = if (name.contains("one")) 440 else 550
            repeat(size/2) { s((kotlin.math.sin(it*2*Math.PI*frequency/rate)*4000).toInt()) }
        }
        val source = File(app.cacheDir,name)
        ZipOutputStream(source.outputStream()).use { zip -> for (track in listOf("1 Opening.wav", "2 Ending.wav")) { zip.putNextEntry(ZipEntry(track)); zip.write(bytes.toByteArray()); zip.closeEntry() } }
        val result = runBlocking { LocalImporter(app,dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/$name")) }
        assertTrue(result,result.startsWith("Imported:")); assertTrue(source.delete())
    }
    @Test fun seed() {
        assertNoInternetNetwork(app); bundle("recovery-one.zip"); bundle("recovery-two.zip")
        val shelf = runBlocking { dao.shelf().first() }
        val one = shelf.first { it.title == "recovery-one" }; val two = shelf.first { it.title == "recovery-two" }
        var client: AudioClient? = null
        try {
            inst.runOnMainSync { client = AudioClient(app) }; waitFor { client!!.controller != null }
            inst.runOnMainSync { client!!.open(one) }; waitFor { client!!.playing }
            inst.runOnMainSync { client!!.enqueue(two) }; waitFor { client!!.controller!!.mediaItemCount == 4 }
            inst.runOnMainSync { client!!.selectTrack(3) }; waitFor { client!!.trackIndex == 3 && client!!.playing }
            inst.runOnMainSync { client!!.seek(9000); client!!.controller!!.pause() }
            waitFor { !client!!.playing && client!!.position >= 9000 }
            SystemClock.sleep(1000)
        } finally { inst.runOnMainSync { client?.close() } }
    }
    @Test fun verify() {
        val shelf = runBlocking { dao.shelf().first() }
        val books = listOf("recovery-one", "recovery-two").map { n -> shelf.first { it.title == n } }
        val ids = books.map { runBlocking { dao.audioForBook(it.id)!! } }
        var client: AudioClient? = null
        try {
            inst.runOnMainSync { client = AudioClient(app) }
            waitFor { client!!.controller?.mediaItemCount == 4 && client!!.trackIndex == 3 }
            inst.runOnMainSync {
                val player = client!!.controller!!
                assertEquals(listOf("${ids[0].id}:0", "${ids[0].id}:1", "${ids[1].id}:0", "${ids[1].id}:1"), (0 until 4).map { player.getMediaItemAt(it).mediaId })
                assertFalse(player.playWhenReady); assertTrue("position=${player.currentPosition}", player.currentPosition in 9000..10500)
            }
        } finally { inst.runOnMainSync { client?.close() } }
    }
    @Test fun removeFirstOriginal() {
        val book = runBlocking { dao.shelf().first().first { it.title == "recovery-one" } }
        val file = runBlocking { dao.audioForBook(book.id)!! }
        assertTrue(File(app.filesDir,"originals/${file.relativePath}").delete())
    }
    @Test fun verifyMissing() {
        val shelf = runBlocking { dao.shelf().first() }
        val books = listOf("recovery-one", "recovery-two").map { n -> shelf.first { it.title == n } }
        val ids = books.map { runBlocking { dao.audioForBook(it.id)!! } }
        var client: AudioClient? = null
        try {
            inst.runOnMainSync { client = AudioClient(app) }
            waitFor { client!!.controller?.mediaItemCount == 2 && client!!.trackIndex == 1 }
            inst.runOnMainSync {
                val player = client!!.controller!!
                assertEquals(listOf("${ids[1].id}:0", "${ids[1].id}:1"), (0 until 2).map { player.getMediaItemAt(it).mediaId })
                assertFalse(player.playWhenReady); assertTrue(player.currentPosition in 9000..10500)
            }
        } finally {
            inst.runOnMainSync { client?.close() }; app.stopService(android.content.Intent(app, AudioPlaybackService::class.java))
            books.zip(ids).forEach { (book,file) -> LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?",arrayOf(book.id)); File(app.filesDir,"originals/${file.relativePath}").delete() }
            app.getSharedPreferences("audio-session",0).edit().clear().commit()
        }
    }
    @Test fun removeCurrentTrack() {
        val book = runBlocking { dao.shelf().first().first { it.title == "recovery-two" } }
        val file = runBlocking { dao.audioForBook(book.id)!! }
        val original = File(app.filesDir,"originals/${file.relativePath}")
        val bytes = java.util.zip.ZipFile(original).use { zip -> zip.getInputStream(zip.getEntry("1 Opening.wav")).readBytes() }
        // The fixture is modified only in this destructive test to simulate a vanished archive member.
        ZipOutputStream(original.outputStream()).use { zip -> zip.putNextEntry(ZipEntry("1 Opening.wav")); zip.write(bytes); zip.closeEntry() }
    }
    @Test fun removeCurrentBook() {
        val book = runBlocking { dao.shelf().first().first { it.title == "recovery-two" } }
        val file = runBlocking { dao.audioForBook(book.id)!! }
        assertTrue(File(app.filesDir,"originals/${file.relativePath}").delete())
    }
    @Test fun verifyCurrentMissing() {
        val shelf = runBlocking { dao.shelf().first() }
        val books = listOf("recovery-one", "recovery-two").map { n -> shelf.first { it.title == n } }
        val ids = books.map { runBlocking { dao.audioForBook(it.id)!! } }
        val expected = InstrumentationRegistry.getArguments().getString("missingKind") ?: "track"
        val saved = runBlocking { dao.listeningPosition(ids[1].id)!! }
        assertEquals(1, saved.trackIndex); assertTrue(saved.positionMs >= 9000)
        var client: AudioClient? = null
        try {
            inst.runOnMainSync { client = AudioClient(app) }
            // Removing one ZIP member changes the archive checksum. The app must reject the
            // entire modified bundle, not salvage a remaining track from untrusted bytes.
            // Removing the book has the same recovery shape: preserve only the other book.
            val count = 2
            waitFor({ client!!.controller?.mediaItemCount == count }) {
                val player = client?.controller
                "kind=$expected, count=${player?.mediaItemCount}, current=${player?.currentMediaItem?.mediaId}, " +
                    "error=${client?.error}, warning=${app.getSharedPreferences("audio-session", 0).getString("queueWarning", null)}, " +
                    "restoring=${app.getSharedPreferences("audio-session", 0).getBoolean("queueRestoring", true)}"
            }
            waitFor({ client!!.error?.contains("current track is unavailable") == true }) {
                val player = client?.controller
                "kind=$expected, count=${player?.mediaItemCount}, current=${player?.currentMediaItem?.mediaId}, " +
                    "error=${client?.error}, warning=${app.getSharedPreferences("audio-session", 0).getString("queueWarning", null)}, " +
                    "restoring=${app.getSharedPreferences("audio-session", 0).getBoolean("queueRestoring", true)}"
            }
            inst.runOnMainSync {
                val player = client!!.controller!!
                val wanted = listOf("${ids[0].id}:0", "${ids[0].id}:1")
                assertEquals(wanted, (0 until count).map { player.getMediaItemAt(it).mediaId })
                assertEquals(wanted.first(),player.currentMediaItem!!.mediaId); assertEquals(0,player.currentPosition)
                assertFalse(player.playWhenReady)
            }
            SystemClock.sleep(1500)
            val after = runBlocking { dao.listeningPosition(ids[1].id)!! }
            assertEquals(saved.trackIndex, after.trackIndex); assertEquals(saved.positionMs, after.positionMs)
        } finally {
            inst.runOnMainSync { client?.close() }; app.stopService(android.content.Intent(app,AudioPlaybackService::class.java))
            books.zip(ids).forEach { (book,file) -> LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?",arrayOf(book.id)); File(app.filesDir,"originals/${file.relativePath}").delete() }
            app.getSharedPreferences("audio-session",0).edit().clear().commit()
        }
    }
}
