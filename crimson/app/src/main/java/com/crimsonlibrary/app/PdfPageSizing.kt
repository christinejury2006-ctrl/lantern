package com.crimsonlibrary.app

import kotlin.math.min
import kotlin.math.roundToInt

/** Bound the PDF raster without stretching unusually tall or wide pages. */
internal object PdfPageSizing {
    fun rasterSize(width: Int, height: Int): Pair<Int, Int> {
        require(width > 0 && height > 0) { "Invalid PDF page dimensions" }
        val scale = min(1000.0 / width, 2000.0 / height)
        return (width * scale).roundToInt().coerceIn(1, 1000) to (height * scale).roundToInt().coerceIn(1, 2000)
    }
}
