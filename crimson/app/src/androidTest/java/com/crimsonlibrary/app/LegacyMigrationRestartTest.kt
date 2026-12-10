package com.crimsonlibrary.app

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Invoked in three separate instrumentation processes, with real app force-stops between phases. */
@RunWith(AndroidJUnit4::class)
class LegacyMigrationRestartTest {
    @Test fun legacyMigrationSurvivesForceStopAndReopen() = runBlocking {
        val phase = InstrumentationRegistry.getArguments().getString("migrationPhase") ?: return@runBlocking
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "assignment08e-migration.db"
        val original = File(app.filesDir, "assignment08e-original.epub")
        val cover = File(app.filesDir, "assignment08e-cover.png")
        if (phase == "seed") {
            app.deleteDatabase(name)
            original.writeText("retained original fixture")
            cover.writeText("retained cover fixture")
            val db = SQLiteDatabase.openOrCreateDatabase(app.getDatabasePath(name).also { it.parentFile?.mkdirs() }, null)
            try {
                db.execSQL("CREATE TABLE books (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL, description TEXT NOT NULL, coverPath TEXT, status TEXT NOT NULL, position INTEGER NOT NULL, lastOpened INTEGER NOT NULL, positionRevision INTEGER NOT NULL DEFAULT 0, importedAt INTEGER NOT NULL, progressPercent INTEGER NOT NULL DEFAULT 0, epubScrollOffset INTEGER NOT NULL DEFAULT 0)")
                db.execSQL("CREATE TABLE book_files (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, format TEXT NOT NULL, relativePath TEXT NOT NULL, bytes INTEGER NOT NULL, sha256 TEXT NOT NULL, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX index_book_files_bookId ON book_files(bookId)")
                db.execSQL("CREATE UNIQUE INDEX index_book_files_sha256 ON book_files(sha256)")
                db.execSQL("CREATE TABLE bookmarks (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, position INTEGER NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX index_bookmarks_bookId ON bookmarks(bookId)")
                db.execSQL("INSERT INTO books VALUES ('legacy','Legacy Title','Legacy Author','Description','assignment08e-cover.png','READING',10003,100,7,30,47,218)")
                db.execSQL("INSERT INTO book_files VALUES ('file','legacy','EPUB','assignment08e-original.epub',25,'legacyhash')")
                db.execSQL("INSERT INTO bookmarks VALUES ('mark','legacy',10003,'Legacy bookmark',77)")
                db.version = 4
            } finally { db.close() }
            return@runBlocking
        }
        val db = Room.databaseBuilder(app, LibraryDatabase::class.java, name).addMigrations(LibraryDatabase.MIGRATION_4_5, LibraryDatabase.MIGRATION_5_6, LibraryDatabase.MIGRATION_6_7, LibraryDatabase.MIGRATION_7_8, LibraryDatabase.MIGRATION_8_9, LibraryDatabase.MIGRATION_9_10, LibraryDatabase.MIGRATION_10_11, LibraryDatabase.MIGRATION_11_12, LibraryDatabase.MIGRATION_12_13, LibraryDatabase.MIGRATION_13_14, LibraryDatabase.MIGRATION_14_15, LibraryDatabase.MIGRATION_15_16, LibraryDatabase.MIGRATION_16_17).build()
        try {
            val dao = db.library()
            val book = dao.getBook("legacy")!!
            assertEquals("Legacy Title", book.title); assertEquals("Legacy Author", book.author)
            assertEquals("Description", book.description); assertEquals("assignment08e-cover.png", book.coverPath)
            assertEquals(10003, book.position); assertEquals(218, book.epubScrollOffset)
            if (phase == "migrate") { assertEquals(47, book.progressPercent); assertEquals(100L, book.lastOpened) }
            else { assertEquals(48, book.progressPercent); assertEquals(101L, book.lastOpened) }
            val mark = dao.bookmarks("legacy").first().single()
            assertEquals("Legacy bookmark", mark.label); assertEquals(10003, mark.position); assertNull(mark.locator)
            assertEquals("legacyhash", dao.allFiles().single().sha256)
            assertEquals("retained original fixture", original.readText()); assertEquals("retained cover fixture", cover.readText())
            if (phase == "migrate") {
                assertNull(book.epubLocator)
                assertEquals(1, dao.saveEpubLocator("legacy", "retained-locator", 48, 101, 8))
            } else if (phase == "verify") {
                assertEquals("retained-locator", book.epubLocator); assertEquals(48, book.progressPercent)
            } else error("Unknown migration test phase")
        } finally {
            db.close()
            if (phase == "verify") { app.deleteDatabase(name); original.delete(); cover.delete() }
        }
    }
}
