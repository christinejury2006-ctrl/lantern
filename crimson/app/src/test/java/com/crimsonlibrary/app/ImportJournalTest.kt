package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.UUID

class ImportJournalTest {
    @get:Rule val temp = TemporaryFolder()
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    @Test fun completedJournalSurvivesRereadAndDetectsCorruption() {
        val p = PendingImport(UUID.randomUUID().toString(), "Book", "TXT", 3, hash)
        val file = temp.newFile("copy").apply { writeText("abc") }
        ImportJournal.write(temp.root, p)
        assertEquals(p, ImportJournal.read(ImportJournal.path(temp.root, p.id)))
        assertTrue(ImportJournal.matches(file, p))
        file.writeText("abd")
        assertFalse(ImportJournal.matches(file, p))
        assertFalse(ImportJournal.matches(temp.newFile("empty"), p))
    }
    @Test fun refusesUnsafeIds() {
        assertThrows(IllegalArgumentException::class.java) { ImportJournal.path(temp.root, "../../bad") }
    }
    @Test fun revisionClockNeverReusesOrMovesBackwards() {
        val first = PositionClock.next(100)
        val second = PositionClock.next(1)
        assertTrue(second > first)
        assertTrue(PositionClock.next(second + 20) > second + 20)
    }
}
