package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OwnedCoverPathTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun resolvesRelativeCoverWithoutAcceptingOtherFilesOrAbsolutePaths() {
        val cover = temporary.newFolder("covers").resolve("cover.png").apply { writeText("cover") }
        val outside = temporary.newFile("outside.png")
        assertEquals(cover.canonicalFile, existingOwnedCover(temporary.root, "covers/cover.png"))
        assertNull(existingOwnedCover(temporary.root, "covers/missing.png"))
        assertNull(existingOwnedCover(temporary.root, "covers/../outside.png"))
        assertNull(existingOwnedCover(temporary.root, outside.absolutePath))
        assertNull(existingOwnedCover(temporary.root, null))
    }
}
