package com.crimsonlibrary.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EpubAnnotationPersistenceTest {
    @Test fun highlightPersistsAgainstExactFileAndIsRemovedWithItsFile() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val bookId = UUID.randomUUID().toString()
        val fileId = UUID.randomUUID().toString()
        val otherFileId = UUID.randomUUID().toString()
        val repository = EpubAnnotationRepository(dao)
        val record = EpubHighlightRecord(
            id = UUID.randomUUID().toString(),
            fileAssetId = fileId,
            locatorJson = "{}",
            quote = "A passage selected from this EPUB.",
            tintArgb = ReadiumEpubAnnotationBridge.DEFAULT_HIGHLIGHT_TINT,
            anchorVersion = ReadiumEpubAnnotationBridge.CURRENT_ANCHOR_VERSION
        )
        try {
            dao.add(
                Book(bookId, "Annotation fixture", "Crimson test"),
                BookFile(fileId, bookId, "EPUB", "$bookId.epub", 0L, "annotation-test-$fileId")
            )
            repository.upsert(fileId, record)
            assertEquals(listOf(record), repository.read(fileId))
            assertTrue("Another file must not see this highlight", repository.read(otherFileId).isEmpty())
            assertEquals(1, repository.remove(fileId, record.id))
            assertTrue(repository.read(fileId).isEmpty())
            repository.upsert(fileId, record)
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(bookId))
            assertTrue("Deleting the owning file must cascade its annotations", repository.read(fileId).isEmpty())
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(bookId))
        }
    }
}
