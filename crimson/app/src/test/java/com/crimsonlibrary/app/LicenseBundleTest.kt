package com.crimsonlibrary.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the licence bundle without an Android device: the catalogue in [LicenseBundle]
 * and the files under `assets/licenses` must describe exactly the same set, every text
 * must be present and readable, and the notices index must attribute every component the
 * release checklist tracks.
 */
class LicenseBundleTest {

    private val root: File = listOf("src/main/assets/licenses", "app/src/main/assets/licenses")
        .map(::File)
        .firstOrNull { it.isDirectory }
        ?: error("assets/licenses not found from ${File(".").absolutePath}")

    @Test
    fun everyCataloguedDocumentShipsAsANonEmptyText() {
        LicenseBundle.documents.forEach { document ->
            val file = File(root, document.asset)
            assertTrue("Missing packaged licence asset: ${document.asset}", file.isFile)
            val text = file.readText()
            assertTrue("${document.asset} is too short to be a licence text", text.length > 200)
            assertTrue("${document.asset} contains NUL bytes", '\u0000' !in text)
        }
    }

    @Test
    fun catalogueAndPackagedAssetsAreTheSameSet() {
        val shipped = (root.listFiles() ?: emptyArray()).filter { it.isFile }.map { it.name }.toSet()
        assertEquals(emptyList<String>(), LicenseBundle.missingFrom(shipped))
        assertEquals(emptyList<String>(), LicenseBundle.uncatalogued(shipped))
    }

    @Test
    fun catalogueEntriesAreUnambiguous() {
        val assets = LicenseBundle.documents.map { it.asset }
        assertEquals("duplicate asset in catalogue", assets.size, assets.toSet().size)
        LicenseBundle.documents.forEach { document ->
            assertTrue("blank title for ${document.asset}", document.title.isNotBlank())
            assertTrue("blank licence for ${document.asset}", document.licence.isNotBlank())
            assertTrue("blank component list for ${document.asset}", document.components.isNotBlank())
        }
    }

    @Test
    fun noticesIndexAttributesEveryTrackedComponent() {
        val index = File(root, LicenseBundle.INDEX).readText().lowercase()
        listOf(
            "readium", "media3", "exoplayer", "pdfium", "guava", "protobuf", "slf4j",
            "desugar", "junrar", "unrar", "jsoup", "checker-qual", "kotlin", "androidx", "firebase"
        ).forEach { component ->
            assertTrue("$component is not attributed in ${LicenseBundle.INDEX}", component in index)
        }
    }

    @Test
    fun gapsAreReportedInBothDirections() {
        assertEquals(listOf("apache-2.0.txt"), LicenseBundle.missingFrom(setOf(LicenseBundle.INDEX)).take(1))
        assertEquals(listOf("stray.txt"), LicenseBundle.uncatalogued(setOf("stray.txt")))
    }
}
