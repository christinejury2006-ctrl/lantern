package com.crimsonlibrary.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
}
