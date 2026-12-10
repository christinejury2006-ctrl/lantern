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
import com.crimsonlibrary.app.storage.BookAccess
import java.io.DataOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class AudioQueueTest {
    private fun wav(file: File, frequency: Int) {
        val rate = 16000; val count = rate * 8; val bytes = count * 2
        DataOutputStream(file.outputStream()).use { out ->
            fun le32(v: Int) { out.writeByte(v); out.writeByte(v shr 8); out.writeByte(v shr 16); out.writeByte(v shr 24) }
            fun le16(v: Int) { out.writeByte(v); out.writeByte(v shr 8) }
            out.writeBytes("RIFF"); le32(36+bytes); out.writeBytes("WAVEfmt "); le32(16); le16(1); le16(1); le32(rate); le32(rate*2); le16(2); le16(16); out.writeBytes("data"); le32(bytes)
            for (i in 0 until count) le16((kotlin.math.sin(i*2*Math.PI*frequency/rate)*4000).toInt())
        }
    }
    @Test fun queuesSecondBookWithoutReplacingFirstAndSavesItsOwnPosition() {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext; assertNoInternetNetwork(app)
        val dao = LibraryDatabase.get(app).library(); val importer = LocalImporter(app,dao)
        val sources = listOf(File(app.cacheDir,"queue-one.wav"), File(app.cacheDir,"queue-two.wav"))
        wav(sources[0],440); wav(sources[1],550)
        sources.forEach { source -> val result = runBlocking { importer.importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/${source.name}")) }; assertTrue(result,result.startsWith("Imported:")); assertTrue(source.delete()) }
        val books = runBlocking { dao.shelf().first().filter { it.title in listOf("queue-one","queue-two") } }
        val one = books.first { it.title == "queue-one" }; val two = books.first { it.title == "queue-two" }
        val fileTwo = runBlocking { dao.audioForBook(two.id)!! }; var client: AudioClient? = null
        fun waitFor(timeout: Long, condition: () -> Boolean) {
            val end = SystemClock.uptimeMillis() + timeout
            while (SystemClock.uptimeMillis() < end) { var ok = false; inst.runOnMainSync { ok = condition() }; if (ok) return; SystemClock.sleep(100) }
            fail("Queue timed out: ${client?.error}")
        }
        try {
            inst.runOnMainSync { client = AudioClient(app) }
            waitFor(15000) { client!!.controller != null }
            inst.runOnMainSync { client!!.open(one) }
            waitFor(30000) { client!!.playing }
            // Exercise the paused-queue recovery path directly. AUDIO_BECOMING_NOISY is a
            // protected system broadcast and cannot be faithfully spoofed by the shell UID.
            inst.runOnMainSync { client!!.controller!!.pause() }
            waitFor(10000) { !client!!.playing && !client!!.controller!!.playWhenReady }
            SystemClock.sleep(1000)
            inst.runOnMainSync { assertFalse(client!!.controller!!.playWhenReady); client!!.controller!!.play() }
            waitFor(10000) { client!!.playing }
            inst.runOnMainSync { client!!.enqueue(two) }
            waitFor(20000) { client!!.controller!!.mediaItemCount == 2 }
            inst.runOnMainSync { client!!.enqueue(two) }
            waitFor(5000) { client!!.error?.contains("already") == true }
            // Wait for the service's timeline callback to acquire both read leases.
            waitFor(5000) {
                val first = BookAccess.offload(app, one.id)
                val second = BookAccess.offload(app, two.id)
                val firstProtected = first == null
                val secondProtected = second == null
                first?.close(); second?.close()
                firstProtected && secondProtected
            }
            assertNull("Current audiobook must remain protected while playing", BookAccess.offload(app, one.id))
            assertNull("Queued audiobook must remain protected before playback reaches it", BookAccess.offload(app, two.id))
            inst.runOnMainSync { assertEquals(2,client!!.controller!!.mediaItemCount); client!!.selectTrack(1) }
            waitFor(20000) { client!!.title == "queue-two" && client!!.playing && client!!.position > 1000 }
            inst.runOnMainSync { client!!.controller!!.pause() }
            val deadline = SystemClock.uptimeMillis() + 15000
            while (SystemClock.uptimeMillis() < deadline && runBlocking { (dao.listeningPosition(fileTwo.id)?.positionMs ?: 0) < 500 }) SystemClock.sleep(100)
            val saved = runBlocking { dao.listeningPosition(fileTwo.id)!! }
            assertEquals(0,saved.trackIndex); assertTrue(saved.positionMs >= 500)
            val queuePrefs = app.getSharedPreferences("audio-session", 0)
            waitFor(5000) { queuePrefs.getString("queue", null) != null }
            inst.runOnMainSync { client!!.controller!!.clearMediaItems() }
            waitFor(5000) {
                client!!.controller!!.mediaItemCount == 0 && queuePrefs.getString("queue", null) == null
            }
        } finally {
            inst.runOnMainSync { client?.close() }; app.stopService(android.content.Intent(app,AudioPlaybackService::class.java))
            books.forEach { book -> LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?",arrayOf(book.id)); File(app.filesDir,"originals/${book.relativePath}").delete() }
            app.getSharedPreferences("audio-session",0).edit().clear().commit(); sources.forEach { it.delete() }
        }
    }
    @Test fun competingAudioFocusPausesAndResumesOnlyAfterTransientLoss() {
        org.junit.Assume.assumeTrue("Requires independently installed focus fixture", InstrumentationRegistry.getArguments().getString("externalFocusFixture") == "true")
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext; assertNoInternetNetwork(app)
        val source = File(app.cacheDir,"queue-one.wav"); wav(source, 440)
        val dao = LibraryDatabase.get(app).library()
        val result = runBlocking { LocalImporter(app,dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/queue-one.wav")) }
        assertTrue(result,result.startsWith("Imported:")); source.delete()
        val book = runBlocking { dao.shelf().first().first { it.title == "queue-one" } }
        val manager = app.getSystemService(android.media.AudioManager::class.java)
        assertNotEquals(app.applicationInfo.uid, app.packageManager.getApplicationInfo("com.crimsonlibrary.focusfixture", 0).uid)
        fun external(action: String) {
            val command = "am broadcast -n com.crimsonlibrary.focusfixture/.FocusReceiver -a test.$action"
            android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        }
        val listener = android.media.AudioManager.OnAudioFocusChangeListener { }
        var client: AudioClient? = null
        fun waitFor(condition: () -> Boolean) {
            val deadline = SystemClock.uptimeMillis() + 15000
            while (SystemClock.uptimeMillis() < deadline) { var done = false; inst.runOnMainSync { done = condition() }; if (done) return; SystemClock.sleep(100) }
            fail("Audio focus test timed out")
        }
        try {
            inst.runOnMainSync { client = AudioClient(app) }; waitFor { client!!.controller != null }
            inst.runOnMainSync { client!!.open(book) }; waitFor { client!!.playing }
            var second: AudioClient? = null
            try {
                inst.runOnMainSync { second = AudioClient(app) }
                waitFor { second!!.controller?.mediaItemCount == 1 && second!!.playing }
                val services = app.getSystemService(android.app.ActivityManager::class.java).getRunningServices(100)
                assertEquals(1, services.count { it.service.className == AudioPlaybackService::class.java.name })
            } finally { inst.runOnMainSync { second?.close() } }
            repeat(2) {
                external("TRANSIENT"); waitFor { !client!!.playing }
                external("ABANDON"); waitFor { client!!.playing }
            }
            external("PERMANENT"); waitFor { !client!!.playing && !client!!.controller!!.playWhenReady }
            external("ABANDON"); SystemClock.sleep(1500)
            inst.runOnMainSync { assertFalse(client!!.playing); assertFalse(client!!.controller!!.playWhenReady); client!!.controller!!.play() }
            waitFor { client!!.playing }
            assertEquals(android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED, manager.requestAudioFocus(listener, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT))
            waitFor { !client!!.playing }
            inst.runOnMainSync { client!!.close(); client = null }; app.stopService(android.content.Intent(app, AudioPlaybackService::class.java))
            waitFor { app.getSystemService(android.app.ActivityManager::class.java).getRunningServices(100).none { it.service.className == AudioPlaybackService::class.java.name } }
            manager.abandonAudioFocus(listener); SystemClock.sleep(1000)
            inst.runOnMainSync { client = AudioClient(app) }
            waitFor { client!!.controller?.mediaItemCount == 1 }
            inst.runOnMainSync { assertFalse(client!!.playing); assertFalse(client!!.controller!!.playWhenReady) }
        } finally {
            manager.abandonAudioFocus(listener); external("ABANDON")
            inst.runOnMainSync { client?.close() }; app.stopService(android.content.Intent(app,AudioPlaybackService::class.java))
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?",arrayOf(book.id)); File(app.filesDir,"originals/${book.relativePath}").delete()
            app.getSharedPreferences("audio-session",0).edit().clear().commit(); source.delete()
        }
    }
}
