package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocxDocumentTest {
    private fun makeDoc(document: String, manifest: Boolean = true): File {
        val file = File.createTempFile("docx-test", ".docx").apply { deleteOnExit() }
        ZipOutputStream(file.outputStream()).use { zip ->
            fun add(name: String, value: String) { zip.putNextEntry(ZipEntry(name)); zip.write(value.toByteArray()); zip.closeEntry() }
            add("[Content_Types].xml", if (manifest) "<Types><Override ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>" else "<Types/>")
            add("word/document.xml", document)
            add("word/numbering.xml", """<w:numbering xmlns:w="urn:w"><w:abstractNum w:abstractNumId="0"><w:lvl w:ilvl="0"><w:numFmt w:val="decimal"/></w:lvl></w:abstractNum><w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num></w:numbering>""")
        }
        return file
    }
    @Test fun preservesHeadingParagraphAndNumberedList() {
        val file = makeDoc("""<w:document xmlns:w="urn:w"><w:body><w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Chapter One</w:t></w:r></w:p><w:p><w:r><w:t>Hello </w:t></w:r><w:r><w:t>world</w:t><w:br/><w:t>again</w:t></w:r></w:p><w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr><w:r><w:t>First</w:t></w:r></w:p><w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr><w:r><w:t>Second</w:t></w:r></w:p></w:body></w:document>""")
        assertEquals("DOCX", FileInspector.detect(file, "book.docx"))
        val paragraphs = DocxDocument.read(file).paragraphs
        assertEquals(1, paragraphs[0].heading); assertEquals("Chapter One", paragraphs[0].text)
        assertEquals("Hello world\nagain", paragraphs[1].text)
        assertEquals("1.", paragraphs[2].listLabel); assertEquals("2.", paragraphs[3].listLabel)
    }
    @Test fun rejectsInvalidOrMissingDocumentBody() {
        assertThrows(IllegalArgumentException::class.java) { DocxDocument.read(makeDoc("<body/>", false)) }
        assertThrows(IllegalStateException::class.java) { DocxDocument.read(makeDoc("<document/>")) }
    }

    @Test fun preservesInlineBoldItalicAndUnderline() {
        val file = makeDoc("""<w:document xmlns:w="urn:w"><w:body><w:p>
            <w:r><w:rPr><w:b/><w:i/><w:u w:val="single"/></w:rPr><w:t>Emphasized</w:t></w:r>
            <w:r><w:t> plain</w:t></w:r>
        </w:p></w:body></w:document>""")
        val paragraph = DocxDocument.read(file).paragraphs.single()
        assertEquals("Emphasized plain", paragraph.text)
        assertTrue(paragraph.runs.first().bold)
        assertTrue(paragraph.runs.first().italic)
        assertTrue(paragraph.runs.first().underline)
        assertFalse(paragraph.runs.last().bold)
    }
}
