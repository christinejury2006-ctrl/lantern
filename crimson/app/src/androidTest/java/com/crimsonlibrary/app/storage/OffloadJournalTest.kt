package com.crimsonlibrary.app.storage

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@RunWith(AndroidJUnit4::class)
class OffloadJournalTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun interruptedOperationsAreReportedWithoutDeletingAnything() {
        val original = File(temp.root, "originals/a.pdf")
        original.parentFile!!.mkdirs(); original.writeText("user bytes")
        val marker = OffloadJournal.begin(temp.root, "book", "a.pdf", "a".repeat(64), "remote")
        assertTrue(OffloadJournal.inspect(temp.root).single().contains("retained"))
        assertEquals("user bytes", original.readText())
        assertTrue(marker.exists())
        original.delete()
        assertTrue(OffloadJournal.inspect(temp.root).single().contains("absent"))
        assertTrue(marker.exists())
    }

    @Test fun rejectsUnsafePaths() {
        assertThrows(IllegalArgumentException::class.java) {
            OffloadJournal.begin(temp.root, "book", "../outside", "a".repeat(64), "remote")
        }
    }
}
