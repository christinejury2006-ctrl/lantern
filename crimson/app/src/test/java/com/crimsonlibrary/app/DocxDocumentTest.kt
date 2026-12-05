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
    @Test fun preservesTableAlignmentFontLinksAndImageReferences() {
        val file = File.createTempFile("docx-structure", ".docx").apply { deleteOnExit() }
        ZipOutputStream(file.outputStream()).use { zip ->
            fun add(name: String, value: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(value); zip.closeEntry() }
            add("[Content_Types].xml", "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml".toByteArray())
            add("word/_rels/document.xml.rels", """<Relationships><Relationship Id="r1" Target="media/pic.png"/><Relationship Id="r2" Target="https://example.org/" TargetMode="External"/><Relationship Id="r3" Target="../../secrets"/></Relationships>""".toByteArray())
            add("word/media/pic.png", byteArrayOf(1,2,3))
            add("word/document.xml", """<w:document xmlns:w="urn:w" xmlns:r="urn:r" xmlns:a="urn:a"><w:body>
                <w:p><w:pPr><w:jc w:val="center"/></w:pPr><w:hyperlink r:id="r2"><w:r><w:rPr><w:sz w:val="28"/></w:rPr><w:t>Linked heading</w:t></w:r></w:hyperlink></w:p>
                <w:tbl><w:tr><w:tc><w:p><w:r><w:t>Left cell</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>Right cell</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
                <w:p><w:r><w:drawing><a:blip r:embed="r1"/><a:blip r:embed="r3"/></w:drawing></w:r></w:p>
                </w:body></w:document>""".toByteArray())
        }
        val doc = DocxDocument.read(file)
        assertEquals("center", doc.paragraphs[0].alignment)
        assertEquals(14f, doc.paragraphs[0].runs[0].sizePt!!, 0.01f)
        assertEquals("https://example.org/", doc.paragraphs[0].runs[0].link)
        val row = doc.blocks[1] as DocxDocument.Block.TableRow
        assertEquals(listOf(listOf(1),listOf(2)), row.cells)
        assertArrayEquals(byteArrayOf(1,2,3), doc.images["r1"])
        assertFalse(doc.images.containsKey("r3"))
    }
    @Test fun internalBookmarksResolveToParagraphsWithoutExternalNavigation() {
        val doc = DocxDocument.read(makeDoc("""<w:document xmlns:w="urn:w"><w:body>
            <w:p><w:hyperlink w:anchor="chapter"><w:r><w:t>Jump</w:t></w:r></w:hyperlink></w:p>
            <w:p><w:bookmarkStart w:id="1" w:name="chapter"/><w:r><w:t>Destination</w:t></w:r><w:bookmarkEnd w:id="1"/></w:p>
            <w:p><w:bookmarkStart w:id="2" w:name="chapter"/><w:r><w:t>Duplicate</w:t></w:r></w:p>
        </w:body></w:document>"""))
        assertEquals("#chapter", doc.paragraphs[0].runs.single().link)
        assertEquals(1, doc.anchors["chapter"])
    }

    @Test fun rejectsOversizedDocumentXmlBeforeParsing() {
        val file = makeDoc("x".repeat(8 * 1024 * 1024 + 1))
        val error = assertThrows(IllegalArgumentException::class.java) { DocxDocument.read(file) }
        assertTrue(error.message.orEmpty().contains("large"))
    }
    @Test fun externalRelationshipRequiresSafeAbsoluteUrl() {
        val file = File.createTempFile("docx-links", ".docx").apply { deleteOnExit() }
        ZipOutputStream(file.outputStream()).use { zip ->
            fun add(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
            add("[Content_Types].xml", "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml")
            add("word/_rels/document.xml.rels", """<Relationships><Relationship Id="good" Target="https://example.org/" TargetMode="External"/><Relationship Id="bad" Target="https://user@example.org/" TargetMode="External"/><Relationship Id="local" Target="file:///private" TargetMode="External"/></Relationships>""")
            add("word/document.xml", """<w:document xmlns:w="urn:w" xmlns:r="urn:r"><w:body><w:p><w:hyperlink r:id="good"><w:r><w:t>Good</w:t></w:r></w:hyperlink><w:hyperlink r:id="bad"><w:r><w:t>Bad</w:t></w:r></w:hyperlink><w:hyperlink r:id="local"><w:r><w:t>Local</w:t></w:r></w:hyperlink></w:p></w:body></w:document>""")
        }
        val runs = DocxDocument.read(file).paragraphs.single().runs
        assertEquals("https://example.org/", runs[0].link)
        assertNull(runs[1].link); assertNull(runs[2].link)
    }

}
