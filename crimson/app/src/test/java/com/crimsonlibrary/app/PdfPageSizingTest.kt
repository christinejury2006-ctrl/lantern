package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test

class PdfPageSizingTest {
    @Test fun boundsKeepTallAndWidePagesProportional() {
        assertEquals(1000 to 1333, PdfPageSizing.rasterSize(300, 400))
        assertEquals(200 to 2000, PdfPageSizing.rasterSize(100, 1000))
        assertEquals(1000 to 200, PdfPageSizing.rasterSize(1000, 200))
    }
    @Test fun coversPreserveTallAndWidePageProportions() {
        assertEquals(80 to 800, PdfPageSizing.coverSize(100, 1000))
        assertEquals(400 to 80, PdfPageSizing.coverSize(1000, 200))
        assertEquals(400 to 533, PdfPageSizing.coverSize(300, 400))
        assertThrows(IllegalArgumentException::class.java) { PdfPageSizing.coverSize(0, 10) }
    }
    @Test fun invalidPageDimensionsFailSafely() {
        assertThrows(IllegalArgumentException::class.java) { PdfPageSizing.rasterSize(0, 10) }
        assertThrows(IllegalArgumentException::class.java) { PdfPageSizing.rasterSize(10, -1) }
    }
    @Test fun extremePageDimensionsAlwaysRespectRasterAllocationBounds() {
        val dimensions = listOf(1, 2, 100, 1000, 100_000, Int.MAX_VALUE)
        for (width in dimensions) for (height in dimensions) {
            val (rasterWidth, rasterHeight) = PdfPageSizing.rasterSize(width, height)
            assertTrue("width $width x $height", rasterWidth in 1..1000)
            assertTrue("height $width x $height", rasterHeight in 1..2000)
            assertTrue("ARGB raster bound", rasterWidth.toLong() * rasterHeight * 4L <= 8_000_000L)
        }
    }

}
