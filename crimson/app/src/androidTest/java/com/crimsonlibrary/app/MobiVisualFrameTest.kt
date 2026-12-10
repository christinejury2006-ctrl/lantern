package com.crimsonlibrary.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MobiVisualFrameTest {
    @get:Rule val compose = createComposeRule()

    @Test fun parchmentDoesNotReplaceReadableContentOrBookmarkControls() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        val file = File.createTempFile("crimson-mobi-frame-", ".mobi", context.cacheDir)
        try {
            val text = "<html><body><p>Readable sample paragraph.</p><p>Second paragraph.</p></body></html>".toByteArray()
            val header = ByteArray(280)
            val h = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
            h.putShort(0, 1); h.putInt(4, text.size); h.putShort(8, 1)
            System.arraycopy("MOBI".toByteArray(), 0, header, 16, 4)
            h.putInt(20, 232); h.putInt(28, 65001); h.putInt(36, 6); h.putInt(84, 248); h.putInt(88, 5)
            System.arraycopy("Frame".toByteArray(), 0, header, 248, 5); h.putInt(108, -1)
            val offset = 96
            val bytes = ByteArray(offset + header.size + text.size)
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            System.arraycopy("BOOKMOBI".toByteArray(), 0, bytes, 60, 8)
            buffer.putShort(76, 2); buffer.putInt(78, offset); buffer.putInt(86, offset + header.size)
            System.arraycopy(header, 0, bytes, offset, header.size)
            System.arraycopy(text, 0, bytes, offset + header.size, text.size)
            file.writeBytes(bytes)
            val dao = db.library()
            runBlocking { dao.add(Book("frame-book", "Frame", "Author"), BookFile("frame-file", "frame-book", "MOBI", "frame", bytes.size.toLong(), "a".repeat(64))) }
            val book = runBlocking { dao.shelf().first().single() }
            compose.setContent { MaterialTheme { MobiReader(book, file, dao, null, { _, _ -> }, {}) } }
            compose.waitUntil(15000) { compose.onAllNodesWithTag("mobi-page-frame").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("mobi-content").assertIsDisplayed()
            compose.onNodeWithText("Readable sample paragraph.").assertIsDisplayed()
            compose.onNodeWithText("Bookmark").assertIsDisplayed()
            compose.onNodeWithText("Contents").assertIsDisplayed()
        } finally {
            db.close()
            file.delete()
        }
    }
}
