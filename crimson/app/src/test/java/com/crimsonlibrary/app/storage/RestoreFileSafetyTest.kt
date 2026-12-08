package com.crimsonlibrary.app.storage

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RestoreFileSafetyTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun occupiedDestinationIsNeverTruncatedOrDeleted() {
        val original = temp.newFile("original").apply { writeText("user original") }
        try {
            claimRestoreDestination(original)
            fail("Must refuse an occupied destination")
        } catch (_: IllegalStateException) { }
        assertEquals("user original", original.readText())
    }

    @Test fun publishingDoesNotReplaceAnExistingOriginal() {
        val original = temp.newFile("existing").apply { writeText("existing original") }
        val stage = temp.newFile("stage").apply { writeText("verified cloud content") }
        try {
            publishRestoredFile(stage, original)
            fail("Must not replace an existing original")
        } catch (_: java.nio.file.FileAlreadyExistsException) { }
        assertEquals("existing original", original.readText())
        assertEquals("verified cloud content", stage.readText())
    }

    @Test fun publishCreatesDestinationWithoutAnotherPayloadCopy() {
        val stage = temp.newFile("stage").apply { writeText("verified cloud content") }
        val destination = File(temp.root, "restored")
        publishRestoredFile(stage, destination)
        assertTrue(java.nio.file.Files.isSameFile(stage.toPath(), destination.toPath()))
        assertTrue(stage.delete())
        assertEquals("verified cloud content", destination.readText())
    }
}
