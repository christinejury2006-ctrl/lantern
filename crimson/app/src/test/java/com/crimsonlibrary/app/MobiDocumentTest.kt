package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MobiDocumentTest {
    private fun fixture(version: Int = 6, encryption: Int = 0, compression: Int = 1, markup: String = "<html><body><h1>Chapter One</h1><p>Hello <b>world</b>.</p></body></html>"): File {
        val html = markup.toByteArray()
        val header = ByteArray(280); val h = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        h.putShort(0,compression.toShort()); h.putInt(4,html.size); h.putShort(8,1); h.putShort(12,encryption.toShort())
        System.arraycopy("MOBI".toByteArray(),0,header,16,4); h.putInt(20,232); h.putInt(28,65001); h.putInt(36,version)
        h.putInt(84,248); h.putInt(88,4); System.arraycopy("Test".toByteArray(),0,header,248,4); h.putInt(108,-1)
        val offset = 78 + 2 * 8 + 2; val all = ByteArray(offset + header.size + html.size); val b = ByteBuffer.wrap(all).order(ByteOrder.BIG_ENDIAN)
        System.arraycopy("BOOKMOBI".toByteArray(),0,all,60,8); b.putShort(76,2); b.putInt(78,offset); b.putInt(86,offset + header.size)
        System.arraycopy(header,0,all,offset,header.size); System.arraycopy(html,0,all,offset+header.size,html.size)
        return File.createTempFile("mobi-unit", ".mobi").apply { writeBytes(all); deleteOnExit() }
    }
    @Test fun readsLegacyMarkupAndMetadata() {
        val file = fixture(); assertEquals("MOBI",FileInspector.detect(file,"test.mobi")); val doc = MobiDocument.read(file)
        assertEquals("Test",doc.title); assertEquals("Chapter One",doc.paragraphs[0].text); assertEquals(1,doc.paragraphs[0].heading)
        assertTrue(doc.paragraphs[1].runs.any { it.text == "world" && it.bold })
    }
    @Test fun rejectsDrmKf8AndUnsupportedCompression() {
        listOf(fixture(encryption=2),fixture(version=8),fixture(compression=17480)).forEach { assertThrows(IllegalArgumentException::class.java) { MobiDocument.read(it) } }
    }
    @Test fun rejectsTruncatedAndInvalidOffsets() {
        val file = fixture(); val bytes = file.readBytes(); ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).putInt(86, 5); file.writeBytes(bytes)
        assertThrows(IllegalArgumentException::class.java) { MobiDocument.read(file) }
    }
    @Test fun probesKindleGenerationWithoutPretendingKf8IsReadable() {
        val legacy = KindleContainer.inspect(fixture())
        assertEquals(KindleContainer.Generation.LEGACY, legacy.generation)
        assertEquals(1, legacy.compression)
        val kf8 = fixture(version = 8)
        assertEquals(KindleContainer.Generation.KF8, KindleContainer.inspect(kf8).generation)
        val error = assertThrows(IllegalArgumentException::class.java) { FileInspector.detect(kf8, "book.azw3") }
        assertTrue(error.message.orEmpty().contains("KF8/AZW3"))
        assertTrue(KindleContainer.inspect(fixture(encryption = 2)).encrypted)
        assertEquals(17480, KindleContainer.inspect(fixture(compression = 17480)).compression)
        assertEquals(KindleContainer.Generation.UNKNOWN, KindleContainer.inspect(fixture(version = 9)).generation)
    }
    @Test fun kindleProbeRejectsTruncationAndHostileRecordTables() {
        val file = fixture(); val bytes = file.readBytes()
        file.writeBytes(bytes.copyOf(100))
        assertThrows(IllegalArgumentException::class.java) { KindleContainer.inspect(file) }
        val bad = fixture(); val data = bad.readBytes()
        ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN).putInt(86, 5); bad.writeBytes(data)
        assertThrows(IllegalArgumentException::class.java) { KindleContainer.inspect(bad) }
    }

    @Test fun legacyMobiSupportsSimpleFragmentLinksWithoutAllowingScripts() {
        val doc = MobiDocument.read(fixture(markup = "<html><body><p><a href='#chapter'>Jump</a> <a href='javascript:alert(1)'>Bad</a></p><h1 id='chapter'>Destination</h1></body></html>"))
        assertEquals("#chapter", doc.paragraphs[0].runs.first().link)
        assertNull(doc.paragraphs[0].runs.last().link)
        assertEquals(1, doc.anchors["chapter"])
    }

}
