package com.crimsonlibrary.app

/** Device-local reader preference; does not change document locations or saved annotations. */
internal object MobiTextSizing {
    const val MIN_PERCENT = 80
    const val MAX_PERCENT = 160
    const val STEP = 10
    fun clamp(percent: Int): Int = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
    fun scaled(base: Float, percent: Int): Float = base * clamp(percent) / 100f
}
