package com.crimsonlibrary.app

/** Input rules shared by the catalogue UI and persistence layer. */
object CatalogueRules {
    fun matchesSearch(query: String, title: String, author: String, series: String, format: String, collections: Collection<String>): Boolean {
        val term = query.trim()
        if (term.isEmpty()) return true
        val formatLabel = when (format) { "HTML_BUNDLE" -> "HTML folder ZIP"; "AUDIO_BUNDLE" -> "audio audiobook tracks"; "AUDIO" -> "audio audiobook"; else -> format }
        return (listOf(title, author, series, formatLabel) + collections).any { it.contains(term, ignoreCase = true) }
    }
    fun collectionName(input: String): String? = input.trim().takeIf { it.isNotEmpty() && it.length <= 80 }
    fun validSeriesNumber(series: String, number: String): Boolean =
        number.isBlank() || (series.isNotBlank() && (number.toIntOrNull() ?: 0) > 0)
}
