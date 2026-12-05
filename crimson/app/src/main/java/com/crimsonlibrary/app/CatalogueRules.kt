package com.crimsonlibrary.app

/** Input rules shared by the catalogue UI and persistence layer. */
object CatalogueRules {
    fun collectionName(input: String): String? = input.trim().takeIf { it.isNotEmpty() && it.length <= 80 }
    fun validSeriesNumber(series: String, number: String): Boolean =
        number.isBlank() || (series.isNotBlank() && (number.toIntOrNull() ?: 0) > 0)
}
