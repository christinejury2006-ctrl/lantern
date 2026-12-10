package com.crimsonlibrary.app

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AudioTrackMigrationTest {
    @Test fun migrationBackfillsLatestCheckpointWithoutChangingLibraryData() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "audio-tracks-${UUID.randomUUID()}.db"
        val seed = Room.databaseBuilder(app, LibraryDatabase::class.java, name).build()
        try {
            val dao = seed.library()
            dao.add(Book("b", "Book", "Author", position = 9), BookFile("f", "b", "AUDIO_BUNDLE", "original.zip", 100, "hash"))
            dao.addBookmark(Bookmark("m", "b", 7, "Mark"))
            dao.insertListeningPosition(ListeningPosition("f", 1234, 4000, 1.25f, 44, false, 50, 2))
        } finally { seed.close() }
        // Simulate the prior schema from a current database, preserving every v15 table.
        SQLiteDatabase.openDatabase(app.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL("DROP TABLE work_edition_links")
            raw.execSQL("DROP TABLE audio_track_positions")
            raw.version = 15
        }
        val migrated = Room.databaseBuilder(app, LibraryDatabase::class.java, name)
            .addMigrations(LibraryDatabase.MIGRATION_15_16, LibraryDatabase.MIGRATION_16_17).build()
        try {
            val dao = migrated.library()
            val original = dao.listeningPosition("f")!!
            val track = dao.audioTrackPositions("f").single()
            assertEquals(1234L, original.positionMs)
            assertEquals(2, original.trackIndex)
            assertEquals(1234L, track.positionMs)
            assertEquals(2, track.trackIndex)
            assertEquals(50L, track.revision)
            assertEquals("original.zip", dao.fileById("f")!!.relativePath)
            assertEquals(9, dao.getBook("b")!!.position)
            assertEquals("Mark", dao.manifestBookmarks("b").single().label)
        } finally { migrated.close(); app.deleteDatabase(name) }
    }

    @Test fun perTrackRevisionsStayIndependentAndCascadeOnFileRemoval() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(app, LibraryDatabase::class.java).build()
        try {
            val dao = db.library()
            dao.add(Book("b", "Book", "Author"), BookFile("f", "b", "AUDIO_BUNDLE", "original.zip", 100, "hash"))
            assertTrue(dao.saveListeningPosition(ListeningPosition("f", 500, 1000, 1f, 10, false, 10, 0)))
            assertTrue(dao.saveListeningPosition(ListeningPosition("f", 200, 1000, 1f, 20, false, 20, 1)))
            assertFalse(dao.saveListeningPosition(ListeningPosition("f", 100, 1000, 1f, 5, false, 5, 0)))
            val tracks = dao.audioTrackPositions("f")
            assertEquals(listOf(0, 1), tracks.map { it.trackIndex })
            assertEquals(listOf(500L, 200L), tracks.map { it.positionMs })
            assertEquals(1, dao.listeningPosition("f")!!.trackIndex)
            db.openHelper.writableDatabase.execSQL("DELETE FROM book_files WHERE id = ?", arrayOf("f"))
            assertTrue(dao.audioTrackPositions("f").isEmpty())
        } finally { db.close() }
    }
}
