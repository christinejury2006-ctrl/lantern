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

    @Test fun shelfAcceptsEveryFormatTheCloudCoverRestorerCanPublish() {
        val id = "123e4567-e89b-12d3-a456-426614174000"
        listOf("png", "jpg", "jpeg", "webp", "gif").forEach { extension ->
            assertTrue(isSupportedOwnedCoverPath("covers/$id.$extension"))
        }
        assertTrue(isSupportedOwnedCoverPath("covers/$id.JPG"))
        assertFalse(isSupportedOwnedCoverPath("covers/$id.svg"))
        assertFalse(isSupportedOwnedCoverPath("covers/../$id.png"))
        assertFalse(isSupportedOwnedCoverPath("covers/$id.png/extra"))
        assertFalse(isSupportedOwnedCoverPath(null))
    }
}
