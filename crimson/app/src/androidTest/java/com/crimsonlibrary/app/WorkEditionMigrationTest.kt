package com.crimsonlibrary.app

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WorkEditionMigrationTest {
    @Test fun existingBooksAreNotAutomaticallyGroupedAndTheirDataSurvives() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "work-migration-${UUID.randomUUID()}.db"
        val initial = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = initial.library()
            dao.add(Book("a", "Same", "Writer", position = 7, epubLocator = "locator"), BookFile("fa", "a", "EPUB", "a.epub", 5, "hash-a"))
            dao.add(Book("b", "Same", "Writer", position = 12), BookFile("fb", "b", "PDF", "b.pdf", 10, "hash-b"))
            dao.addBookmark(Bookmark("m", "a", 7, "Mark"))
            dao.upsertEpubAnnotation(EpubAnnotation("h", "fa", "locator", "quote", 0, 1))
        } finally { initial.close() }
        SQLiteDatabase.openDatabase(app.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL("DROP TABLE work_edition_links")
            raw.version = 16
        }
        val migrated = Room.databaseBuilder(app, LibraryDatabase::class.java, name)
            .addMigrations(LibraryDatabase.MIGRATION_16_17).build()
        try {
            val dao = migrated.library()
            assertTrue(dao.workEditionLinks().first().isEmpty())
            assertEquals(7, dao.getBook("a")!!.position)
            assertEquals("locator", dao.getBook("a")!!.epubLocator)
            assertEquals("a.epub", dao.fileById("fa")!!.relativePath)
            assertEquals("Mark", dao.manifestBookmarks("a").single().label)
            assertEquals("quote", dao.epubAnnotations("fa").single().quote)
            assertEquals(12, dao.getBook("b")!!.position)
        } finally { migrated.close(); app.deleteDatabase(name) }
    }

    @Test fun explicitGroupingPersistsAndDoesNotMergeUnrelatedGroups() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "works-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = db.library()
            listOf("a", "b", "c", "d").forEach { id ->
                dao.add(Book(id, "Title", "Author"), BookFile("f$id", id, if (id == "a") "EPUB" else "PDF", "$id.file", 10, "hash-$id"))
            }
            assertFalse(dao.linkEditions("a", "missing"))
            assertFalse(dao.linkEditions("a", "a"))
            assertTrue(dao.workEditionLinks().first().isEmpty())
            assertTrue(dao.linkEditions("a", "b"))
            assertTrue(dao.linkEditions("c", "d"))
            assertFalse(dao.linkEditions("a", "c"))
            assertNotEquals(dao.workEditionLink("a")!!.workId, dao.workEditionLink("c")!!.workId)
            assertTrue(dao.unlinkEditions("a", "b"))
            assertNull(dao.workEditionLink("b"))
            assertFalse(dao.unlinkEditions("a", "c"))
            assertTrue(dao.linkEditions("a", "b"))
        } finally { db.close() }
        val reopened = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = reopened.library()
            assertEquals(dao.workEditionLink("a")!!.workId, dao.workEditionLink("b")!!.workId)
            assertEquals("EPUB", dao.fileById("fa")!!.format)
            reopened.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf("b"))
            assertNull(dao.workEditionLink("b"))
            assertNotNull(dao.workEditionLink("a"))
        } finally { reopened.close(); app.deleteDatabase(name) }
    }
}
