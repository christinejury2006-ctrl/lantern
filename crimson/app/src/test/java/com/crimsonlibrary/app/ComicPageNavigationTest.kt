package com.crimsonlibrary.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComicPageNavigationTest {
    @Test fun convertsHumanPageNumbersToStoredIndices() {
        assertEquals(0, comicPageIndex("1", 300))
        assertEquals(299, comicPageIndex("300", 300))
        assertEquals(11, comicPageIndex("012", 300))
    }

    @Test fun rejectsInvalidOutOfRangeAndOverflowingInput() {
        listOf("", "0", "301", "-1", "+1", "1.0", " 1", "1a", "9999999999", "١").forEach {
            assertNull(it, comicPageIndex(it, 300))
        }
        assertNull(comicPageIndex("1", 0))
        assertNull(comicPageIndex("1", -1))
    }
}
