package com.crimsonlibrary.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EpubAnnotationOwnershipTest {
    @Test fun collisionCannotMoveOrReplaceAnotherFilesHighlight() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        try {
            val dao = db.library()
            dao.add(Book("a", "A", "Author"), BookFile("fa", "a", "EPUB", "a.epub", 1, "hash-a"))
            dao.add(Book("b", "B", "Author"), BookFile("fb", "b", "EPUB", "b.epub", 1, "hash-b"))
            dao.upsertEpubAnnotation(EpubAnnotation("id", "fa", "original", "quote", 0, 1, 10, 11))
            try {
                dao.upsertEpubAnnotation(EpubAnnotation("id", "fb", "other", "other", 0, 1, 20, 21))
                fail("cross-file annotation replacement must be rejected")
            } catch (_: IllegalArgumentException) { }
            assertEquals("original", dao.epubAnnotations("fa").single().locatorJson)
            assertTrue(dao.epubAnnotations("fb").isEmpty())
            dao.upsertEpubAnnotation(EpubAnnotation("id", "fa", "updated", "quote", 0, 1, 99, 100))
            assertEquals(10L, dao.epubAnnotations("fa").single().createdAt)
        } finally { db.close() }
    }
}
