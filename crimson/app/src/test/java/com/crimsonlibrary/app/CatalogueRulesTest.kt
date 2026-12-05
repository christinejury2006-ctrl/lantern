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
}
