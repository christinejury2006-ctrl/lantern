package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test

class CatalogueRulesTest {
    @Test fun collectionNamesAreTrimmedAndBounded() {
        assertEquals("Blossom", CatalogueRules.collectionName("  Blossom  "))
        assertNull(CatalogueRules.collectionName("  "))
        assertNotNull(CatalogueRules.collectionName("x".repeat(80)))
        assertNull(CatalogueRules.collectionName("x".repeat(81)))
    }
    @Test fun optionalSeriesNumberMustBePositiveAndHaveSeries() {
        assertTrue(CatalogueRules.validSeriesNumber("", ""))
        assertTrue(CatalogueRules.validSeriesNumber("Moon", "2"))
        assertFalse(CatalogueRules.validSeriesNumber("", "2"))
        assertFalse(CatalogueRules.validSeriesNumber("Moon", "0"))
        assertFalse(CatalogueRules.validSeriesNumber("Moon", "-1"))
        assertFalse(CatalogueRules.validSeriesNumber("Moon", "abc"))
        assertFalse(CatalogueRules.validSeriesNumber("Moon", "99999999999999"))
    }
    @Test fun catalogueSearchIncludesFormatsAndCollections() {
        fun matches(query: String) = CatalogueRules.matchesSearch(query, "A book", "An author", "Moon cycle", "AUDIO_BUNDLE", listOf("Winter shelf"))
        listOf("book", "AUTHOR", "moon", "audiobook", "WINTER", "  ").forEach { assertTrue(it, matches(it)) }
        assertFalse(matches("summer"))
        assertTrue(CatalogueRules.matchesSearch("html", "Title", "Author", "", "HTML_BUNDLE", emptyList()))
    }


    @Test fun isbnNormalisationValidatesBothCheckDigitSchemes() {
        assertEquals("9780306406157", CatalogueRules.normaliseIsbn("978-0-306-40615-7"))
        assertEquals("0306406152", CatalogueRules.normaliseIsbn("0-306-40615-2"))
        assertNull(CatalogueRules.normaliseIsbn("9780306406158"))
        assertNull(CatalogueRules.normaliseIsbn("not-an-isbn"))
        // A terminal X is a valid ISBN-10 check digit when the weighted sum is divisible by 11.
        assertEquals("097522980X", CatalogueRules.normaliseIsbn("0-975-22980-X"))
        assertNull(CatalogueRules.normaliseIsbn("1234567890"))
    }

    @Test fun asinNormalisationAcceptsOpaqueTenCharacterIdsButNotIsbns() {
        assertEquals("B012345678", CatalogueRules.normaliseAsin(" b012345678 "))
        assertNull(CatalogueRules.normaliseAsin("9780306406157"))
        assertNull(CatalogueRules.normaliseAsin("short"))
    }
}
