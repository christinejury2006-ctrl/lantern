package com.crimsonlibrary.app

import kotlin.math.min
import kotlin.math.roundToInt

/** Bound the PDF raster without stretching unusually tall or wide pages. */
internal object PdfPageSizing {
    fun rasterSize(width: Int, height: Int): Pair<Int, Int> = fit(width, height, 1000, 2000)

    fun coverSize(width: Int, height: Int): Pair<Int, Int> = fit(width, height, 400, 800)

    private fun fit(width: Int, height: Int, maxWidth: Int, maxHeight: Int): Pair<Int, Int> {
        require(width > 0 && height > 0) { "Invalid PDF page dimensions" }
        val scale = min(maxWidth.toDouble() / width, maxHeight.toDouble() / height)
        return (width * scale).roundToInt().coerceIn(1, maxWidth) to
            (height * scale).roundToInt().coerceIn(1, maxHeight)
    }
}
