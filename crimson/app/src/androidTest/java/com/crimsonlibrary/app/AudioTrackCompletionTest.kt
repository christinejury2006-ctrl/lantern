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
class AudioTrackCompletionTest {
    @Test fun completedTrackDoesNotMarkEntireBundleCompleted() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), LibraryDatabase::class.java).build()
        try {
            val dao = db.library()
            dao.add(Book("book", "Story", "Author"), BookFile("file", "book", "AUDIO_BUNDLE", "story.zip", 10, "hash"))
            val lastActive = ListeningPosition("file", 1000, 1000, 1f, 10, false, 1, 0)
            assertTrue(dao.saveListeningPosition(lastActive, trackCompleted = true))
            assertFalse(dao.listeningPosition("file")!!.completed)
            assertTrue(dao.audioTrackPositions("file").single().completed)
        } finally { db.close() }
    }
}
