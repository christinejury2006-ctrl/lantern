package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TextMetadataTest {
    @Test fun htmlUsesDocumentAndOpenGraphMetadata() {
        val file = File.createTempFile("crimson-metadata", ".html")
        try {
            file.writeText("""
                <!doctype html><html><head>
                <title>Fallback title</title>
                <meta property="og:title" content="The Glass Garden">
                <meta name="author" content="A. Writer">
                <meta name="description" content="A botanical mystery.">
                <meta name="isbn" content="978-0-306-40615-7">
                <meta name="publisher" content="Example Press">
                <meta name="date" content="2024-03-12">
                <meta name="language" content="en">
                </head><body><h1>Chapter One</h1></body></html>
            """.trimIndent())
            val metadata = TextMetadata.html(file)
            assertEquals("The Glass Garden", metadata.title)
            assertEquals("A. Writer", metadata.author)
            assertEquals("A botanical mystery.", metadata.description)
            assertEquals("9780306406157", metadata.isbn)
            assertEquals("Example Press", metadata.publisher)
            assertEquals("2024-03-12", metadata.publicationDate)
            assertEquals("en", metadata.language)
        } finally { file.delete() }
    }

    @Test fun htmlFallsBackToHeadingAndBodyWhenMetadataIsMissing() {
        val file = File.createTempFile("crimson-metadata", ".html")
        try {
            file.writeText("<html><head></head><body><h1>Garden Notes</h1><p>Collected observations from the greenhouse.</p></body></html>")
            val metadata = TextMetadata.html(file)
            assertEquals("Garden Notes", metadata.title)
            assertEquals("Collected observations from the greenhouse.", metadata.description)
            assertNull(metadata.author)
        } finally { file.delete() }
    }

    @Test fun plainTextUsesShortFirstLineAsTitleAndFollowingTextAsDescription() {
        val file = File.createTempFile("crimson-metadata", ".txt")
        try {
            file.writeText("The Glass Garden\n\nA botanical mystery set in an old greenhouse.\nA second paragraph.")
            val metadata = TextMetadata.plainText(file)
            assertEquals("The Glass Garden", metadata.title)
            assertEquals("A botanical mystery set in an old greenhouse. A second paragraph.", metadata.description)
        } finally { file.delete() }
    }

    @Test fun plainTextDoesNotPromoteLongOpeningParagraphToTitle() {
        val file = File.createTempFile("crimson-metadata", ".txt")
        try {
            val opening = "A".repeat(220)
            file.writeText("$opening\n\nThe actual body begins here.")
            val metadata = TextMetadata.plainText(file)
            assertNull(metadata.title)
            assertTrue(metadata.description!!.startsWith(opening))
        } finally { file.delete() }
    }

    @Test fun htmlRejectsInvalidEditionIdentifiers() {
        val file = File.createTempFile("crimson-metadata", ".html")
        try {
            file.writeText("<html><head><meta name=\"isbn\" content=\"9780306406158\"></head><body>Text</body></html>")
            val metadata = TextMetadata.html(file)
            assertNull(metadata.isbn)
        } finally { file.delete() }
    }
}
