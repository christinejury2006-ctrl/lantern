package com.crimsonlibrary.app.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudFirstFormatSupportTest {
    @Test fun everyActiveFormatCanUseCloudFirstImport() {
        listOf("PDF", "EPUB", "MOBI", "AUDIO", "AUDIO_BUNDLE", "COMIC_CBZ", "COMIC_CBR")
            .forEach { assertTrue("$it should support cloud-first import", CloudFirstFormatSupport.supports(it)) }
    }

    @Test fun retiredFormatsStayOutOfCloudFirstImport() {
        listOf("DOCX", "TXT", "HTML", "HTML_BUNDLE", "AZW3", "KF8")
            .forEach { assertFalse("$it must remain retired", CloudFirstFormatSupport.supports(it)) }
    }

    @Test fun audioPayloadsUseTheirCorrectTransportMimeTypes() {
        assertEquals("audio/mpeg", CloudFirstFormatSupport.mimeType("AUDIO", "book.mp3"))
        assertEquals("audio/mp4", CloudFirstFormatSupport.mimeType("AUDIO", "book.m4b"))
        assertEquals("audio/wav", CloudFirstFormatSupport.mimeType("AUDIO", "book.wav"))
        assertEquals("application/zip", CloudFirstFormatSupport.mimeType("AUDIO_BUNDLE"))
    }
}
