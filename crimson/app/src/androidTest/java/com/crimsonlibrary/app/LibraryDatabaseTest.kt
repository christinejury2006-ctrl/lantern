package com.crimsonlibrary.app

import androidx.room.Room
import com.crimsonlibrary.app.storage.CloudLibraryManifest
import com.crimsonlibrary.app.storage.ManifestAnnotation
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class LibraryDatabaseTest {
    private lateinit var db: LibraryDatabase
    @Before fun create() { db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java).build() }
    @After fun close() { db.close() }

    /**
     * Bundled EPUB fixture with its actual size and hash. Recovery calls
     * BookMetadata.extract, which requires a valid EPUB; the previous "abc"
     * placeholder (size 3, hash of "abc") failed extraction and was retained
     * as "Retained an import journal..." instead of being recovered.
     * Bundled asset: readium-gutenberg-25545.epub (161291 bytes,
     * e347761940e47f7e5072a9521bfafafc0edee5333426b188f32762ab27252c9e).
     */
    private fun bundledEpubBytes(): ByteArray =
        InstrumentationRegistry.getInstrumentation().context.assets
            .open("readium-gutenberg-25545.epub").use { it.readBytes() }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
    @Test fun duplicateHashRollsBackBookInsert() = runBlocking {
        val dao = db.library()
        dao.add(Book("a", "One", "Unknown"), BookFile("f1", "a", "TXT", "a", 1, "same"))
        try { dao.add(Book("b", "Two", "Unknown"), BookFile("f2", "b", "TXT", "b", 1, "same")) }
        catch (_: android.database.sqlite.SQLiteConstraintException) { }
        assertEquals(1, dao.countHash("same"))
        assertEquals(0, dao.countBook("b"))
    }
    @Test fun verifiedCloudCopyMetadataPersistsWithBook() = runBlocking {
        val dao = db.library()
        dao.add(Book("cloud-book", "Cloud book", "Author"), BookFile("cloud-file", "cloud-book", "PDF", "cloud-book", 12, "cloud-hash"))
        val copy = CloudCopy("cloud-book", "google_drive", "drive-id", "cloud-book", "Cloud book", "application/pdf", 12, "abc123", true)
        dao.saveCloudCopy(copy)
        assertEquals(copy, dao.cloudCopy("cloud-book"))
        assertEquals(1, dao.cloudCopies().first().size)
    }

    @Test fun restoredEpubAnnotationsAttachToNewLocalFileIdentity() = runBlocking {
        val dao = db.library()
        val hash = "a".repeat(64)
        val annotation = ManifestAnnotation(
            id = "highlight-1",
            locatorJson = "{\"href\":\"chapter.xhtml\"}",
            quote = "A selected passage",
            tintArgb = 0x66F2C94C,
            anchorVersion = 1,
            createdAtEpochMillis = 100L,
            updatedAtEpochMillis = 120L
        )
        val manifest = CloudLibraryManifest(
            bookId = "restored-epub",
            originalObjectKey = "restored-epub",
            originalSha256 = hash,
            originalSizeBytes = 128L,
            displayName = "restored.epub",
            mimeType = "application/epub+zip",
            format = "EPUB",
            title = "Restored",
            author = "Author",
            annotations = listOf(annotation),
            updatedAtEpochMillis = 150L
        )
        dao.addRestoredBook(
            Book("restored-epub", "Restored", "Author"),
            BookFile("new-local-file-id", "restored-epub", "EPUB", "restored.epub", 128L, hash),
            CloudCopy("restored-epub", "google_drive", "remote-id", "restored-epub",
                "restored.epub", "application/epub+zip", 128L, hash, true),
            manifest
        )

        val restored = dao.epubAnnotations("new-local-file-id").single()
        assertEquals("new-local-file-id", restored.fileAssetId)
        assertEquals(annotation.locatorJson, restored.locatorJson)
        assertEquals(annotation.quote, restored.quote)
        assertEquals(annotation.tintArgb, restored.tintArgb)
        assertEquals(annotation.anchorVersion, restored.anchorVersion)
        assertEquals(annotation.createdAtEpochMillis, restored.createdAt)
        assertEquals(annotation.updatedAtEpochMillis, restored.updatedAt)
        assertTrue(dao.epubAnnotations("old-file-id").isEmpty())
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
        val root = java.io.File(testRoot, "originals").apply { mkdirs() }
        val epubBytes = bundledEpubBytes()
        val size = epubBytes.size.toLong()
        val hash = sha256(epubBytes)
        val id = java.util.UUID.randomUUID().toString()
        val p = PendingImport(id, "Recovered", "EPUB", size, hash, sourceVerified = true)
        java.io.File(root, ".$id.partial").writeBytes(epubBytes)
        ImportJournal.write(root, p)
        val importer = LocalImporter(app, db.library(), java.io.File(testRoot, "originals"))
        assertEquals(emptyList<String>(), importer.recover())
        assertEquals(1, db.library().countBook(id))
        assertArrayEquals(epubBytes, java.io.File(root, id).readBytes())
        assertEquals(emptyList<String>(), importer.recover())
        // Corruption: same size, flipped byte, original hash in journal. Must be retained, not imported.
        val badId = java.util.UUID.randomUUID().toString()
        val bad = p.copy(id = badId)
        val corrupted = epubBytes.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0xFF).toByte() }
        java.io.File(root, ".$badId.partial").writeBytes(corrupted)
        ImportJournal.write(root, bad)
        assertEquals(1, importer.recover().size)
        assertEquals(0, db.library().countBook(badId))
        assertArrayEquals(corrupted, java.io.File(root, ".$badId.partial").readBytes())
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
        val root = java.io.File(testRoot, "originals").apply { mkdirs() }
        val epubBytes = bundledEpubBytes()
        val size = epubBytes.size.toLong()
        val hash = sha256(epubBytes)
        val id = java.util.UUID.randomUUID().toString()
        val p = PendingImport(id, "Published", "EPUB", size, hash, sourceVerified = true)
        java.io.File(root, id).writeBytes(epubBytes)
        ImportJournal.write(root, p)
        val missingId = java.util.UUID.randomUUID().toString()
        ImportJournal.write(root, p.copy(id = missingId))
        val issues = LocalImporter(app, db.library(), java.io.File(testRoot, "originals")).recover()
        assertEquals(1, db.library().countBook(id))
        assertEquals(0, db.library().countBook(missingId))
        assertArrayEquals(epubBytes, java.io.File(root, id).readBytes())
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
    @Test fun versionTwoMigrationRetainsBooksAndAddsBookmarks() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "migration-" + java.util.UUID.randomUUID() + ".db"
        val raw = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(app.getDatabasePath(name).also { it.parentFile?.mkdirs() }, null)
        try {
            raw.execSQL("CREATE TABLE books (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL, description TEXT NOT NULL, coverPath TEXT, status TEXT NOT NULL, position INTEGER NOT NULL, lastOpened INTEGER NOT NULL, positionRevision INTEGER NOT NULL DEFAULT 0, importedAt INTEGER NOT NULL)")
            raw.execSQL("CREATE TABLE book_files (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, format TEXT NOT NULL, relativePath TEXT NOT NULL, bytes INTEGER NOT NULL, sha256 TEXT NOT NULL, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_book_files_bookId ON book_files(bookId)")
            raw.execSQL("CREATE UNIQUE INDEX index_book_files_sha256 ON book_files(sha256)")
            raw.execSQL("INSERT INTO books VALUES ('b','Existing','Author','',NULL,'READING',12,1,3,1)")
            raw.execSQL("INSERT INTO book_files VALUES ('f','b','TXT','b',3,'hash')")
            raw.version = 2
        } finally { raw.close() }
        val migrated = Room.databaseBuilder(app, LibraryDatabase::class.java, name).addMigrations(LibraryDatabase.MIGRATION_2_3, LibraryDatabase.MIGRATION_3_4, LibraryDatabase.MIGRATION_4_5, LibraryDatabase.MIGRATION_5_6, LibraryDatabase.MIGRATION_6_7, LibraryDatabase.MIGRATION_7_8, LibraryDatabase.MIGRATION_8_9, LibraryDatabase.MIGRATION_9_10, LibraryDatabase.MIGRATION_10_11, LibraryDatabase.MIGRATION_11_12, LibraryDatabase.MIGRATION_12_13, LibraryDatabase.MIGRATION_13_14, LibraryDatabase.MIGRATION_14_15, LibraryDatabase.MIGRATION_15_16, LibraryDatabase.MIGRATION_16_17).build()
        try {
            val dao = migrated.library()
            assertEquals(12, dao.getBook("b")!!.position)
            assertEquals(0, dao.getBook("b")!!.progressPercent)
            dao.addBookmark(Bookmark("mark", "b", 12, "Saved", 1))
            assertEquals("Saved", dao.bookmarks("b").first().single().label)
        } finally { migrated.close(); app.deleteDatabase(name) }
    }
    @Test fun versionFourMigrationPreservesLegacyBookmarksAndLocations() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "migration-4-" + java.util.UUID.randomUUID() + ".db"
        val raw = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(app.getDatabasePath(name).also { it.parentFile?.mkdirs() }, null)
        try {
            raw.execSQL("CREATE TABLE books (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL, description TEXT NOT NULL, coverPath TEXT, status TEXT NOT NULL, position INTEGER NOT NULL, lastOpened INTEGER NOT NULL, positionRevision INTEGER NOT NULL DEFAULT 0, importedAt INTEGER NOT NULL, progressPercent INTEGER NOT NULL DEFAULT 0, epubScrollOffset INTEGER NOT NULL DEFAULT 0)")
            raw.execSQL("CREATE TABLE book_files (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, format TEXT NOT NULL, relativePath TEXT NOT NULL, bytes INTEGER NOT NULL, sha256 TEXT NOT NULL, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_book_files_bookId ON book_files(bookId)")
            raw.execSQL("CREATE UNIQUE INDEX index_book_files_sha256 ON book_files(sha256)")
            raw.execSQL("CREATE TABLE bookmarks (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, position INTEGER NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_bookmarks_bookId ON bookmarks(bookId)")
            raw.execSQL("INSERT INTO books VALUES ('b','Existing','Author','',NULL,'READING',10003,1,7,1,47,218)")
            raw.execSQL("INSERT INTO book_files VALUES ('f','b','EPUB','b',3,'hash')")
            raw.execSQL("INSERT INTO bookmarks VALUES ('m','b',10003,'Old mark',1)")
            raw.version = 4
        } finally { raw.close() }
        val migrated = Room.databaseBuilder(app, LibraryDatabase::class.java, name).addMigrations(LibraryDatabase.MIGRATION_4_5, LibraryDatabase.MIGRATION_5_6, LibraryDatabase.MIGRATION_6_7, LibraryDatabase.MIGRATION_7_8, LibraryDatabase.MIGRATION_8_9, LibraryDatabase.MIGRATION_9_10, LibraryDatabase.MIGRATION_10_11, LibraryDatabase.MIGRATION_11_12, LibraryDatabase.MIGRATION_12_13, LibraryDatabase.MIGRATION_13_14, LibraryDatabase.MIGRATION_14_15, LibraryDatabase.MIGRATION_15_16, LibraryDatabase.MIGRATION_16_17).build()
        try {
            val dao = migrated.library()
            val old = dao.getBook("b")!!
            assertEquals(10003, old.position); assertEquals(218, old.epubScrollOffset); assertEquals(null, old.epubLocator)
            assertEquals(10003, dao.bookmarks("b").first().single().position)
            assertEquals(null, dao.bookmarks("b").first().single().locator)
            assertEquals(1, dao.saveEpubLocator("b", "{\"href\":\"chapter.xhtml\"}", 50, 2, 8))
            assertEquals(0, dao.saveEpubLocator("b", "stale", 1, 3, 7))
            assertEquals(10003, dao.getBook("b")!!.position)
        } finally { migrated.close(); app.deleteDatabase(name) }
    }
    @Test fun readiumLocatorsAndBookmarksRemainIndependentPerBook() = runBlocking {
        val dao = db.library()
        dao.add(Book("a", "A", "Author A"), BookFile("fa", "a", "EPUB", "a", 1, "hash-a"))
        dao.add(Book("b", "B", "Author B"), BookFile("fb", "b", "EPUB", "b", 1, "hash-b"))
        assertEquals(1, dao.saveEpubLocator("a", "locator-a", 10, 1, 5))
        assertEquals(1, dao.saveEpubLocator("b", "locator-b", 70, 2, 6))
        assertEquals(0, dao.saveEpubLocator("a", "old", 0, 3, 4))
        dao.addBookmark(Bookmark("ma", "a", 0, "A passage", locator = "mark-a"))
        dao.addBookmark(Bookmark("mb", "b", 0, "B passage", locator = "mark-b"))
        assertEquals("locator-a", dao.getBook("a")!!.epubLocator)
        assertEquals("locator-b", dao.getBook("b")!!.epubLocator)
        assertEquals("mark-a", dao.bookmarks("a").first().single().locator)
        assertEquals("mark-b", dao.bookmarks("b").first().single().locator)
    }
    @Test fun epubScrollCheckpointIsRevisionGuardedAndPersistsOnReopen() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "epub-offset-" + java.util.UUID.randomUUID() + ".db"
        val first = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = first.library()
            dao.add(Book("b", "Book", "Author"), BookFile("f", "b", "EPUB", "b", 3, "hash"))
            assertEquals(1, dao.saveEpubPosition("b", 10003, 47, 218, 3, 5))
            assertEquals(0, dao.saveEpubPosition("b", 0, 1, 0, 4, 4))
        } finally { first.close() }
        val second = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val saved = second.library().getBook("b")!!
            assertEquals(10003, saved.position)
            assertEquals(218, saved.epubScrollOffset)
            assertEquals(47, saved.progressPercent)
            assertEquals(5L, saved.positionRevision)
        } finally { second.close(); app.deleteDatabase(name) }
    }
    @Test fun collectionsAndSeriesSurviveReopenWithoutChangingBooks() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "catalogue-" + java.util.UUID.randomUUID() + ".db"
        val first = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = first.library()
            dao.add(Book("a", "A", "Author"), BookFile("fa", "a", "EPUB", "a", 1, "hash-a"))
            dao.add(Book("b", "B", "Author"), BookFile("fb", "b", "PDF", "b", 1, "hash-b"))
            dao.saveEpubLocator("a", "saved-locator", 42, 1, 3)
            assertTrue(dao.createCollection("  Favourites  "))
            assertEquals(false, dao.createCollection("favourites"))
            val collection = dao.collections().first().single()
            dao.addToCollection(CollectionBook(collection.id, "a"))
            dao.addToCollection(CollectionBook(collection.id, "a"))
            assertEquals(1, dao.updateCatalogueMetadata("a", "A", "Author", "Description", "Moon Cycle", 2, null, null, null, null, null))
            assertEquals(1, dao.collectionMemberships().first().size)
        } finally { first.close() }
        val reopened = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = reopened.library()
            val collection = dao.collections().first().single()
            assertEquals("Favourites", collection.name)
            assertEquals("a", dao.collectionMemberships().first().single().bookId)
            assertEquals("Moon Cycle", dao.getBook("a")!!.series)
            assertEquals(2, dao.getBook("a")!!.seriesNumber?.toInt())
            assertEquals("saved-locator", dao.getBook("a")!!.epubLocator)
            assertEquals("hash-a", dao.fileByHash("hash-a")!!.sha256)
            dao.deleteCollection(collection.id)
            assertTrue(dao.collectionMemberships().first().isEmpty())
            assertEquals(1, dao.countBook("a")); assertEquals(1, dao.countBook("b"))
        } finally { reopened.close(); app.deleteDatabase(name) }
    }
    @Test fun versionFiveMigrationPreservesCatalogueAndInitializesCollections() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "migration5-" + java.util.UUID.randomUUID() + ".db"
        val raw = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(app.getDatabasePath(name).also { it.parentFile?.mkdirs() }, null)
        try {
            raw.execSQL("CREATE TABLE books (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL, description TEXT NOT NULL, coverPath TEXT, status TEXT NOT NULL, position INTEGER NOT NULL, lastOpened INTEGER NOT NULL, positionRevision INTEGER NOT NULL DEFAULT 0, importedAt INTEGER NOT NULL, progressPercent INTEGER NOT NULL DEFAULT 0, epubScrollOffset INTEGER NOT NULL DEFAULT 0, epubLocator TEXT)")
            raw.execSQL("CREATE TABLE book_files (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, format TEXT NOT NULL, relativePath TEXT NOT NULL, bytes INTEGER NOT NULL, sha256 TEXT NOT NULL, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_book_files_bookId ON book_files(bookId)")
            raw.execSQL("CREATE UNIQUE INDEX index_book_files_sha256 ON book_files(sha256)")
            raw.execSQL("CREATE TABLE bookmarks (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, position INTEGER NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL, locator TEXT, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_bookmarks_bookId ON bookmarks(bookId)")
            raw.execSQL("INSERT INTO books VALUES ('b','Existing','Author','Description','covers/old.png','READING',7,1,3,1,42,21,'locator')")
            raw.execSQL("INSERT INTO book_files VALUES ('f','b','EPUB','original',3,'hash')")
            raw.execSQL("INSERT INTO bookmarks VALUES ('m','b',7,'Mark',1,'bookmark-locator')")
            raw.version = 5
        } finally { raw.close() }
        val db = Room.databaseBuilder(app, LibraryDatabase::class.java, name).addMigrations(LibraryDatabase.MIGRATION_5_6, LibraryDatabase.MIGRATION_6_7, LibraryDatabase.MIGRATION_7_8, LibraryDatabase.MIGRATION_8_9, LibraryDatabase.MIGRATION_9_10, LibraryDatabase.MIGRATION_10_11, LibraryDatabase.MIGRATION_11_12, LibraryDatabase.MIGRATION_12_13, LibraryDatabase.MIGRATION_13_14, LibraryDatabase.MIGRATION_14_15, LibraryDatabase.MIGRATION_15_16, LibraryDatabase.MIGRATION_16_17).build()
        try {
            val dao = db.library(); val book = dao.getBook("b")!!
            assertEquals("Existing", book.title); assertEquals("covers/old.png", book.coverPath)
            assertEquals("locator", book.epubLocator); assertEquals(42, book.progressPercent)
            assertEquals("", book.series); assertEquals(null, book.seriesNumber)
            assertEquals("bookmark-locator", dao.bookmarks("b").first().single().locator)
            assertEquals("hash", dao.fileByHash("hash")!!.sha256)
            assertTrue(dao.collections().first().isEmpty())
        } finally { db.close(); app.deleteDatabase(name) }
    }


    @Test fun recommendationDecisionsAndMetadataSurviveDatabaseReopen() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "recommendations-" + java.util.UUID.randomUUID() + ".db"
        val metadata = """{"id":"volume-1","title":"The Book","authors":["Writer"],"categories":["Fantasy"]}"""
        val first = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = first.library()
            dao.saveRecommendationDecision(RecommendationDecision("volume-1", "title:the book|author:writer", "The Book", "Writer", "SAVED", 10, metadata))
            assertEquals(metadata, dao.recommendationDecisions("SAVED").single().metadataJson)
            dao.saveRecommendationDecision(RecommendationDecision("volume-2", "title:another|author:writer", "Another", "Writer", "OWNED", 20, null))
            dao.saveRecommendationDecision(RecommendationDecision("volume-3", "title:third|author:writer", "Third", "Writer", "DISMISSED", 30, null))
            dao.saveRecommendationDecision(RecommendationDecision("volume-1", "isbn:9780000000001", "The Book", "Writer", "OWNED", 40, """{"id":"volume-1","title":"The Book","authors":["Writer"],"categories":["Fantasy","Adventure"]}"""))
            assertEquals(3, dao.allRecommendationDecisions().size)
            assertEquals(0, dao.recommendationDecisions("SAVED").size)
            assertEquals("isbn:9780000000001", dao.recommendationDecisions("OWNED").first { it.volumeId == "volume-1" }.workKey)
        } finally { first.close() }

        val reopened = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = reopened.library()
            assertEquals(listOf("OWNED", "DISMISSED", "OWNED"), dao.allRecommendationDecisions().map { it.decision })
            assertEquals(0, dao.recommendationDecisions("SAVED").size)
            assertEquals("""{"id":"volume-1","title":"The Book","authors":["Writer"],"categories":["Fantasy","Adventure"]}""", dao.recommendationDecisions("OWNED").first { it.volumeId == "volume-1" }.metadataJson)
            assertEquals(1, dao.removeRecommendationDecision("volume-1"))
            assertEquals(2, dao.allRecommendationDecisions().size)
        } finally { reopened.close(); app.deleteDatabase(name) }
    }

    @Test fun archiveAndTrashPreserveFilesAndRestorePreviousShelfState() = runBlocking {
        val dao = db.library()
        dao.add(Book("book", "Book", "Author"), BookFile("file", "book", "EPUB", "book", 3, "hash"))
        assertEquals(1, dao.saveEpubLocator("book", "saved-locator", 42, 1, 5))
        dao.addBookmark(Bookmark("mark", "book", 42, "A saved place"))
        assertEquals(1, dao.archiveBook("book", 100))
        assertTrue(dao.shelf().first().isEmpty())
        assertEquals(1, dao.archivedShelf().first().size)

        assertEquals(1, dao.moveBookToTrash("book", 200))
        assertTrue(dao.archivedShelf().first().isEmpty())
        assertEquals(1, dao.trashShelf().first().size)
        assertEquals("TRASHED", dao.getBook("book")!!.libraryState)

        assertEquals(1, dao.restoreTrashedBook("book"))
        assertEquals(1, dao.archivedShelf().first().size)
        assertEquals("ARCHIVED", dao.getBook("book")!!.libraryState)
        assertEquals(1, dao.restoreArchivedBook("book"))
        assertEquals(1, dao.shelf().first().size)

        assertEquals("saved-locator", dao.getBook("book")!!.epubLocator)
        assertEquals("A saved place", dao.bookmarks("book").first().single().label)
        assertEquals("hash", dao.fileById("file")!!.sha256)
    }

    @Test fun trashRestoreReturnsAnActiveBookToTheMainShelf() = runBlocking {
        val dao = db.library()
        dao.add(Book("active", "Active", "Author"), BookFile("file-active", "active", "TXT", "active", 1, "active-hash"))
        assertEquals(1, dao.moveBookToTrash("active", 300))
        assertEquals(1, dao.restoreTrashedBook("active"))
        assertEquals(1, dao.shelf().first().size)
        assertTrue(dao.archivedShelf().first().isEmpty())
        assertTrue(dao.trashShelf().first().isEmpty())
    }

    @Test fun listeningProgressIsIndependentAndRevisionGuarded() = runBlocking {
        val dao = db.library()
        dao.add(Book("ebook", "Story", "Author"), BookFile("epub", "ebook", "EPUB", "e", 1, "h1"))
        dao.add(Book("audio", "Story audio", "Author"), BookFile("wav", "audio", "AUDIO", "a", 2, "h2"))
        dao.saveEpubLocator("ebook", "passage", 33, 10, 5)
        assertTrue(dao.saveListeningPosition(ListeningPosition("wav", 15000, 45000, 1.25f, 20, false, 10)))
        assertEquals(false, dao.saveListeningPosition(ListeningPosition("wav", 0, 45000, 1f, 21, false, 9)))
        assertEquals(15000L, dao.listeningPosition("wav")!!.positionMs)
        assertEquals("passage", dao.getBook("ebook")!!.epubLocator)
        assertEquals(0, dao.getBook("audio")!!.position)
        db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf("audio"))
        assertEquals(false, dao.saveListeningPosition(ListeningPosition("wav", 20000, 45000, 1f, 22, false, 11)))
        assertEquals(null, dao.listeningPosition("wav"))
        assertEquals("passage", dao.getBook("ebook")!!.epubLocator)
    }
    @Test fun versionSixMigrationAddsListeningStateWithoutTouchingBooks() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "audio-v6-migration-" + java.util.UUID.randomUUID() + ".db"
        val raw = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(
            app.getDatabasePath(name).also { it.parentFile?.mkdirs() }, null
        )
        try {
            raw.execSQL("CREATE TABLE books (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL, description TEXT NOT NULL, coverPath TEXT, status TEXT NOT NULL, position INTEGER NOT NULL, lastOpened INTEGER NOT NULL, positionRevision INTEGER NOT NULL DEFAULT 0, importedAt INTEGER NOT NULL, progressPercent INTEGER NOT NULL DEFAULT 0, epubScrollOffset INTEGER NOT NULL DEFAULT 0, epubLocator TEXT, series TEXT NOT NULL DEFAULT '', seriesNumber INTEGER)")
            raw.execSQL("CREATE TABLE book_files (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, format TEXT NOT NULL, relativePath TEXT NOT NULL, bytes INTEGER NOT NULL, sha256 TEXT NOT NULL, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_book_files_bookId ON book_files(bookId)")
            raw.execSQL("CREATE UNIQUE INDEX index_book_files_sha256 ON book_files(sha256)")
            raw.execSQL("CREATE TABLE bookmarks (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, position INTEGER NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL, locator TEXT, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_bookmarks_bookId ON bookmarks(bookId)")
            raw.execSQL("CREATE TABLE collections (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
            raw.execSQL("CREATE UNIQUE INDEX index_collections_name ON collections(name)")
            raw.execSQL("CREATE TABLE collection_books (collectionId TEXT NOT NULL, bookId TEXT NOT NULL, PRIMARY KEY(collectionId, bookId), FOREIGN KEY(collectionId) REFERENCES collections(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_collection_books_bookId ON collection_books(bookId)")
            raw.execSQL("INSERT INTO books VALUES ('b','Existing','Author','Description',NULL,'READING',7,1,3,1,42,21,'locator','Series',2)")
            raw.execSQL("INSERT INTO book_files VALUES ('f','b','EPUB','b',3,'hash')")
            raw.execSQL("INSERT INTO bookmarks VALUES ('m','b',7,'Mark',1,'bookmark-locator')")
            raw.version = 6
        } finally { raw.close() }

        val migrated = Room.databaseBuilder(app, LibraryDatabase::class.java, name)
            .addMigrations(LibraryDatabase.MIGRATION_6_7, LibraryDatabase.MIGRATION_7_8, LibraryDatabase.MIGRATION_8_9, LibraryDatabase.MIGRATION_9_10, LibraryDatabase.MIGRATION_10_11, LibraryDatabase.MIGRATION_11_12, LibraryDatabase.MIGRATION_12_13, LibraryDatabase.MIGRATION_13_14, LibraryDatabase.MIGRATION_14_15, LibraryDatabase.MIGRATION_15_16, LibraryDatabase.MIGRATION_16_17).build()
        try {
            val dao = migrated.library()
            val book = dao.getBook("b")!!
            assertEquals("Existing", book.title)
            assertEquals("locator", book.epubLocator)
            assertEquals("ACTIVE", book.libraryState)
            assertEquals(null, book.archivedAt)
            assertEquals(null, book.trashedAt)
            assertEquals(7, book.position)
            assertEquals("bookmark-locator", dao.bookmarks("b").first().single().locator)
            assertEquals(1, dao.shelf().first().size)
            assertTrue(dao.archivedShelf().first().isEmpty())
            assertTrue(dao.trashShelf().first().isEmpty())
            assertTrue(dao.cloudCopies().first().isEmpty())
        } finally { migrated.close(); app.deleteDatabase(name) }
    }

    @Test fun versionSevenMigrationAddsLifecycleStateWithoutTouchingBooks() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "lifecycle-migration-" + java.util.UUID.randomUUID() + ".db"
        val raw = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(
            app.getDatabasePath(name).also { it.parentFile?.mkdirs() }, null
        )
        try {
            raw.execSQL("CREATE TABLE books (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL, description TEXT NOT NULL, coverPath TEXT, status TEXT NOT NULL, position INTEGER NOT NULL, lastOpened INTEGER NOT NULL, positionRevision INTEGER NOT NULL DEFAULT 0, importedAt INTEGER NOT NULL, progressPercent INTEGER NOT NULL DEFAULT 0, epubScrollOffset INTEGER NOT NULL DEFAULT 0, epubLocator TEXT, series TEXT NOT NULL DEFAULT '', seriesNumber INTEGER)")
            raw.execSQL("CREATE TABLE book_files (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, format TEXT NOT NULL, relativePath TEXT NOT NULL, bytes INTEGER NOT NULL, sha256 TEXT NOT NULL, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_book_files_bookId ON book_files(bookId)")
            raw.execSQL("CREATE UNIQUE INDEX index_book_files_sha256 ON book_files(sha256)")
            raw.execSQL("CREATE TABLE bookmarks (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, position INTEGER NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL, locator TEXT, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_bookmarks_bookId ON bookmarks(bookId)")
            raw.execSQL("CREATE TABLE collections (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
            raw.execSQL("CREATE UNIQUE INDEX index_collections_name ON collections(name)")
            raw.execSQL("CREATE TABLE collection_books (collectionId TEXT NOT NULL, bookId TEXT NOT NULL, PRIMARY KEY(collectionId, bookId), FOREIGN KEY(collectionId) REFERENCES collections(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_collection_books_bookId ON collection_books(bookId)")
            raw.execSQL("CREATE TABLE listening_positions (fileId TEXT NOT NULL PRIMARY KEY, positionMs INTEGER NOT NULL, durationMs INTEGER NOT NULL, speed REAL NOT NULL, lastPlayed INTEGER NOT NULL, completed INTEGER NOT NULL, revision INTEGER NOT NULL, FOREIGN KEY(fileId) REFERENCES book_files(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("INSERT INTO books VALUES ('b','Existing','Author','Description',NULL,'READING',7,1,3,1,42,21,'locator','Series',2)")
            raw.execSQL("INSERT INTO book_files VALUES ('f','b','EPUB','b',3,'hash')")
            raw.execSQL("INSERT INTO bookmarks VALUES ('m','b',7,'Mark',1,'bookmark-locator')")
            raw.version = 7
        } finally { raw.close() }

        val migrated = Room.databaseBuilder(app, LibraryDatabase::class.java, name)
            .addMigrations(LibraryDatabase.MIGRATION_7_8, LibraryDatabase.MIGRATION_8_9, LibraryDatabase.MIGRATION_9_10, LibraryDatabase.MIGRATION_10_11, LibraryDatabase.MIGRATION_11_12, LibraryDatabase.MIGRATION_12_13, LibraryDatabase.MIGRATION_13_14, LibraryDatabase.MIGRATION_14_15, LibraryDatabase.MIGRATION_15_16, LibraryDatabase.MIGRATION_16_17).build()
        try {
            val dao = migrated.library()
            val book = dao.getBook("b")!!
            assertEquals("Existing", book.title)
            assertEquals("locator", book.epubLocator)
            assertEquals("ACTIVE", book.libraryState)
            assertEquals(null, book.archivedAt)
            assertEquals(null, book.trashedAt)
            assertEquals(7, book.position)
            assertEquals("bookmark-locator", dao.bookmarks("b").first().single().locator)
            assertEquals(1, dao.shelf().first().size)
            assertTrue(dao.archivedShelf().first().isEmpty())
            assertTrue(dao.trashShelf().first().isEmpty())
            assertTrue(dao.cloudCopies().first().isEmpty())
        } finally { migrated.close(); app.deleteDatabase(name) }
    }

    @Test fun divergentVersionEightFromReaderBranchRetainsTrackAndAddsLifecycle() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "reader-v8-migration-" + java.util.UUID.randomUUID() + ".db"
        val raw = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(
            app.getDatabasePath(name).also { it.parentFile?.mkdirs() }, null
        )
        try {
            raw.execSQL("CREATE TABLE books (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL, description TEXT NOT NULL, coverPath TEXT, status TEXT NOT NULL, position INTEGER NOT NULL, lastOpened INTEGER NOT NULL, positionRevision INTEGER NOT NULL DEFAULT 0, importedAt INTEGER NOT NULL, progressPercent INTEGER NOT NULL DEFAULT 0, epubScrollOffset INTEGER NOT NULL DEFAULT 0, epubLocator TEXT, series TEXT NOT NULL DEFAULT '', seriesNumber INTEGER)")
            raw.execSQL("CREATE TABLE book_files (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, format TEXT NOT NULL, relativePath TEXT NOT NULL, bytes INTEGER NOT NULL, sha256 TEXT NOT NULL, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_book_files_bookId ON book_files(bookId)")
            raw.execSQL("CREATE UNIQUE INDEX index_book_files_sha256 ON book_files(sha256)")
            raw.execSQL("CREATE TABLE bookmarks (id TEXT NOT NULL PRIMARY KEY, bookId TEXT NOT NULL, position INTEGER NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL, locator TEXT, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_bookmarks_bookId ON bookmarks(bookId)")
            raw.execSQL("CREATE TABLE collections (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
            raw.execSQL("CREATE UNIQUE INDEX index_collections_name ON collections(name)")
            raw.execSQL("CREATE TABLE collection_books (collectionId TEXT NOT NULL, bookId TEXT NOT NULL, PRIMARY KEY(collectionId, bookId), FOREIGN KEY(collectionId) REFERENCES collections(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX index_collection_books_bookId ON collection_books(bookId)")
            raw.execSQL("CREATE TABLE listening_positions (fileId TEXT NOT NULL PRIMARY KEY, positionMs INTEGER NOT NULL, durationMs INTEGER NOT NULL, speed REAL NOT NULL, lastPlayed INTEGER NOT NULL, completed INTEGER NOT NULL, revision INTEGER NOT NULL, FOREIGN KEY(fileId) REFERENCES book_files(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("INSERT INTO books VALUES ('b','Existing','Author','Description',NULL,'READING',7,1,3,1,42,21,'locator','Series',2)")
            raw.execSQL("INSERT INTO book_files VALUES ('f','b','EPUB','b',3,'hash')")
            raw.execSQL("INSERT INTO bookmarks VALUES ('m','b',7,'Mark',1,'bookmark-locator')")
            raw.execSQL("ALTER TABLE listening_positions ADD COLUMN trackIndex INTEGER NOT NULL DEFAULT 0")
            raw.execSQL("INSERT INTO listening_positions VALUES ('f',12000,90000,1.25,42,0,11,2)")
            raw.version = 8
        } finally { raw.close() }

        val migrated = Room.databaseBuilder(app, LibraryDatabase::class.java, name)
            .addMigrations(LibraryDatabase.MIGRATION_8_9, LibraryDatabase.MIGRATION_9_10, LibraryDatabase.MIGRATION_10_11, LibraryDatabase.MIGRATION_11_12, LibraryDatabase.MIGRATION_12_13, LibraryDatabase.MIGRATION_13_14, LibraryDatabase.MIGRATION_14_15, LibraryDatabase.MIGRATION_15_16, LibraryDatabase.MIGRATION_16_17).build()
        try {
            val dao = migrated.library()
            val book = dao.getBook("b")!!
            assertEquals(2, dao.listeningPosition("f")!!.trackIndex)
            assertEquals(12000L, dao.listeningPosition("f")!!.positionMs)
            assertEquals("Existing", book.title)
            assertEquals("locator", book.epubLocator)
            assertEquals("ACTIVE", book.libraryState)
            assertEquals(null, book.archivedAt)
            assertEquals(null, book.trashedAt)
            assertEquals(7, book.position)
            assertEquals("bookmark-locator", dao.bookmarks("b").first().single().locator)
            assertEquals(1, dao.shelf().first().size)
            assertTrue(dao.archivedShelf().first().isEmpty())
            assertTrue(dao.trashShelf().first().isEmpty())
            assertTrue(dao.cloudCopies().first().isEmpty())
        } finally { migrated.close(); app.deleteDatabase(name) }
    }

    @Test fun versionThirteenMigrationPreservesListeningAndAddsTrackIndex() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "audio-v7-" + java.util.UUID.randomUUID() + ".db"
        val initial = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            initial.library().add(Book("a", "Audio", "Author"), BookFile("f", "a", "AUDIO", "a", 10, "hash"))
            initial.library().saveListeningPosition(ListeningPosition("f", 12000, 90000, 1.25f, 42, false, 11, 0))
            initial.library().savePosition("a", 44, 42, 5)
        } finally { initial.close() }
        val raw = android.database.sqlite.SQLiteDatabase.openDatabase(app.getDatabasePath(name).path, null, android.database.sqlite.SQLiteDatabase.OPEN_READWRITE)
        try {
            raw.execSQL("DROP TABLE work_edition_links")
            raw.execSQL("DROP TABLE audio_track_positions")
            raw.execSQL("ALTER TABLE listening_positions RENAME TO listening_v8")
            raw.execSQL("CREATE TABLE listening_positions (fileId TEXT NOT NULL PRIMARY KEY, positionMs INTEGER NOT NULL, durationMs INTEGER NOT NULL, speed REAL NOT NULL, lastPlayed INTEGER NOT NULL, completed INTEGER NOT NULL, revision INTEGER NOT NULL, FOREIGN KEY(fileId) REFERENCES book_files(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("INSERT INTO listening_positions SELECT fileId,positionMs,durationMs,speed,lastPlayed,completed,revision FROM listening_v8")
            raw.execSQL("DROP TABLE listening_v8"); raw.execSQL("DROP TABLE epub_annotations"); raw.execSQL("DROP TABLE IF EXISTS room_master_table"); raw.version = 13
        } finally { raw.close() }
        val migrated = Room.databaseBuilder(app, LibraryDatabase::class.java, name).addMigrations(LibraryDatabase.MIGRATION_13_14, LibraryDatabase.MIGRATION_14_15, LibraryDatabase.MIGRATION_15_16, LibraryDatabase.MIGRATION_16_17).build()
        try {
            val dao = migrated.library(); val saved = dao.listeningPosition("f")!!
            assertEquals(12000L, saved.positionMs); assertEquals(1.25f, saved.speed, 0.001f); assertEquals(0, saved.trackIndex); assertEquals(44, dao.getBook("a")!!.position)
            assertTrue(dao.saveListeningPosition(saved.copy(positionMs = 3000, trackIndex = 2, revision = 12)))
            assertEquals(false, dao.saveListeningPosition(saved.copy(positionMs = 1000, trackIndex = 0, revision = 11)))
            assertEquals(2, dao.listeningPosition("f")!!.trackIndex)
        } finally { migrated.close(); app.deleteDatabase(name) }
    }

    @Test fun durableCloudTransferStateAndProgressPersistInRoom() = runBlocking {
        val dao = db.library()
        val transfer = com.crimsonlibrary.app.storage.CloudTransferRecord(
            id = "transfer-1",
            direction = com.crimsonlibrary.app.storage.CloudTransferDirection.IMPORT_UPLOAD,
            status = com.crimsonlibrary.app.storage.CloudTransferStatus.QUEUED,
            phase = com.crimsonlibrary.app.storage.CloudTransferPhase.ACQUIRE_SOURCE,
            sourceUri = "content://provider/document/1",
            sourceDisplayName = "A book.epub",
            persistedSourceGrant = true
        )
        dao.insertCloudTransfer(transfer)
        assertEquals(transfer, dao.cloudTransfer("transfer-1"))
        assertEquals(1, dao.transitionCloudTransfer(
            "transfer-1", listOf("QUEUED"), "RUNNING", "STAGE_SOURCE", null, null
        ))
        assertEquals(1, dao.updateCloudTransferProgress("transfer-1", 512L, 1024L, "STAGE_SOURCE"))
        assertEquals(1, dao.transitionCloudTransfer(
            "transfer-1", listOf("RUNNING"), "WAITING_FOR_AUTH", "UPLOAD_ORIGINAL",
            "AUTH_REQUIRED", "Drive permission needs attention"
        ))
        val saved = dao.activeCloudTransfers().first().single()
        assertEquals("WAITING_FOR_AUTH", saved.status)
        assertEquals(512L, saved.bytesTransferred)
        assertEquals(1024L, saved.totalBytes)
        assertEquals("content://provider/document/1", saved.sourceUri)
        assertEquals(0, dao.updateCloudTransferProgress("transfer-1", 900L, 1024L, "UPLOAD_ORIGINAL"))
    }

    @Test fun terminalTransferCannotBeRevivedByStaleWorkerTransition() = runBlocking {
        val dao = db.library()
        dao.insertCloudTransfer(com.crimsonlibrary.app.storage.CloudTransferRecord(
            id = "terminal", direction = "IMPORT_UPLOAD", status = "SUCCEEDED",
            phase = "CLEANUP", completedAt = 100L
        ))
        assertEquals(0, dao.transitionCloudTransfer(
            "terminal", listOf("QUEUED", "RUNNING"), "RUNNING", "UPLOAD_ORIGINAL", null, null
        ))
        assertEquals("SUCCEEDED", dao.cloudTransfer("terminal")!!.status)
        assertEquals(1, dao.deleteTerminalCloudTransfer("terminal"))
        assertEquals(null, dao.cloudTransfer("terminal"))
    }

}
