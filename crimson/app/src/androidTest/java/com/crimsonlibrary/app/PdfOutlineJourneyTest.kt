package com.crimsonlibrary.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PdfOutlineJourneyTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun nestedOutlinePreservesOrderDepthAndPageDestination() {
        val pdf = temporary.newFile("nested-outline.pdf")
        pdf.writeBytes(minimalPdfWithNestedOutline())

        val entries = PdfOutlineReader.read(
            InstrumentationRegistry.getInstrumentation().targetContext,
            pdf
        )

        assertEquals(listOf("Part One", "Chapter One", "Appendix"), entries.map { it.title })
        assertEquals(listOf(0, 1, 0), entries.map { it.level })
        assertEquals(listOf(0, 0, 0), entries.map { it.pageIndex })
    }

    private fun minimalPdfWithNestedOutline(): ByteArray {
        val objects = listOf(
            "<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << >> /Contents 4 0 R >>",
            "<< /Length 0 >>\nstream\n\nendstream",
            "<< /Type /Outlines /First 6 0 R /Last 8 0 R /Count 3 >>",
            "<< /Title (Part One) /Parent 5 0 R /First 7 0 R /Last 7 0 R /Next 8 0 R /Count 1 /Dest [3 0 R /Fit] >>",
            "<< /Title (Chapter One) /Parent 6 0 R /Dest [3 0 R /Fit] >>",
            "<< /Title (Appendix) /Parent 5 0 R /Prev 6 0 R /Dest [3 0 R /Fit] >>"
        )
        val output = StringBuilder("%PDF-1.7\n")
        val offsets = mutableListOf(0)
        objects.forEachIndexed { index, body ->
            offsets += output.length
            output.append("${index + 1} 0 obj\n").append(body).append("\nendobj\n")
        }
        val xrefOffset = output.length
        output.append("xref\n0 ${objects.size + 1}\n")
        output.append("0000000000 65535 f \n")
        offsets.drop(1).forEach { offset ->
            output.append(offset.toString().padStart(10, '0')).append(" 00000 n \n")
        }
        output.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\n")
        output.append("startxref\n").append(xrefOffset).append("\n%%EOF\n")
        return output.toString().toByteArray(Charsets.ISO_8859_1)
    }
}
