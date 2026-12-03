package com.crimsonlibrary.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryDatabaseTest {
    private lateinit var db: LibraryDatabase
    @Before fun create() { db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java).build() }
    @After fun close() { db.close() }
    @Test fun duplicateHashRollsBackBookInsert() = runBlocking {
        val dao = db.library()
        dao.add(Book("a", "One", "Unknown"), BookFile("f1", "a", "TXT", "a", 1, "same"))
        try { dao.add(Book("b", "Two", "Unknown"), BookFile("f2", "b", "TXT", "b", 1, "same")) }
        catch (_: android.database.sqlite.SQLiteConstraintException) { }
        assertEquals(1, dao.countHash("same"))
        assertEquals(0, dao.countBook("b"))
    }
    @Test fun stalePositionCannotOverwriteNewerRevision() = runBlocking {
        val dao = db.library()
        dao.add(Book("a", "One", "Unknown"), BookFile("f1", "a", "TXT", "a", 1, "hash"))
        assertEquals(1, dao.savePosition("a", 77, 1, 2))
        assertEquals(0, dao.savePosition("a", 5, 2, 1))
        assertEquals(77, dao.getBook("a")!!.position)
        assertEquals(2L, dao.getBook("a")!!.positionRevision)
    }
    @Test fun journaledCopyIsRecoveredAndCorruptionIsNotImported() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val testRoot = java.io.File(app.cacheDir, "recovery-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        val context = object : android.content.ContextWrapper(app) {
            override fun getFilesDir(): java.io.File = testRoot
        }
        val root = java.io.File(testRoot, "originals").apply { mkdirs() }
        val id = java.util.UUID.randomUUID().toString()
        val p = PendingImport(id, "Recovered", "TXT", 3, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sourceVerified = true)
        java.io.File(root, ".$id.partial").writeText("abc")
        ImportJournal.write(root, p)
        val importer = LocalImporter(context, db.library())
        assertEquals(emptyList<String>(), importer.recover())
        assertEquals(1, db.library().countBook(id))
        assertEquals("abc", java.io.File(root, id).readText())
        assertEquals(emptyList<String>(), importer.recover())
        val badId = java.util.UUID.randomUUID().toString()
        val bad = p.copy(id = badId)
        java.io.File(root, ".$badId.partial").writeText("abd")
        ImportJournal.write(root, bad)
        assertEquals(1, importer.recover().size)
        assertEquals(0, db.library().countBook(badId))
        assertEquals("abd", java.io.File(root, ".$badId.partial").readText())
    }
    @Test fun committedPositionSurvivesDatabaseCloseAndReopen() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "position-test-" + java.util.UUID.randomUUID() + ".db"
        val first = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = first.library()
            dao.add(Book("book", "Test", "Unknown"), BookFile("file", "book", "TXT", "book", 3, "hash"))
            assertEquals(1, dao.savePosition("book", 42, 1, 5))
        } finally { first.close() }
        val second = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            assertEquals(42, second.library().getBook("book")!!.position)
            assertEquals(5L, second.library().getBook("book")!!.positionRevision)
            assertEquals(0, second.library().savePosition("book", 3, 2, 4))
        } finally { second.close(); app.deleteDatabase(name) }
    }
    @Test fun publishedCopyWithoutRecordIsRecoveredAndMissingCopyIsNotInvented() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val testRoot = java.io.File(app.cacheDir, "published-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        val context = object : android.content.ContextWrapper(app) { override fun getFilesDir() = testRoot }
        val root = java.io.File(testRoot, "originals").apply { mkdirs() }
        val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        val id = java.util.UUID.randomUUID().toString()
        val p = PendingImport(id, "Published", "TXT", 3, hash, sourceVerified = true)
        java.io.File(root, id).writeText("abc")
        ImportJournal.write(root, p)
        val missingId = java.util.UUID.randomUUID().toString()
        ImportJournal.write(root, p.copy(id = missingId))
        val issues = LocalImporter(context, db.library()).recover()
        assertEquals(1, db.library().countBook(id))
        assertEquals(0, db.library().countBook(missingId))
        assertEquals("abc", java.io.File(root, id).readText())
        assertEquals(1, issues.size)
        assertTrue(ImportJournal.path(root, missingId).exists())
    }
    @Test fun editedMetadataPersistsWithoutChangingOriginalOrPosition() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "metadata-test-" + java.util.UUID.randomUUID() + ".db"
        val first = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = first.library()
            dao.add(Book("book", "Filename", "Unknown author"), BookFile("file", "book", "TXT", "book", 3, "hash"))
            assertEquals(1, dao.savePosition("book", 42, 1, 5))
            assertEquals(1, dao.updateMetadata("book", "A title", "An author", "Description"))
            assertEquals(0, dao.updateMetadata("missing", "Title", "Author", ""))
        } finally { first.close() }
        val second = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = second.library()
            val book = dao.getBook("book")!!
            assertEquals("A title", book.title)
            assertEquals("An author", book.author)
            assertEquals(42, book.position)
            assertEquals(5L, book.positionRevision)
            assertEquals("hash", dao.fileByHash("hash")!!.sha256)
        } finally { second.close(); app.deleteDatabase(name) }
    }
}
