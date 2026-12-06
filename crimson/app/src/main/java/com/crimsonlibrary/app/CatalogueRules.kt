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

    /** Returns a canonical ISBN-10/13 only when its check digit is valid. */
    fun normaliseIsbn(value: String): String? {
        val candidate = value.trim().replace(Regex("(?i)^urn:isbn:"), "")
            .filter { it.isDigit() || it.equals('X', ignoreCase = true) }.uppercase()
        return candidate.takeIf { isValidIsbn(it) }
    }

    fun isValidIsbn(value: String): Boolean = when (value.length) {
        10 -> {
            if (!value.matches(Regex("[0-9]{9}[0-9X]"))) false
            else value.mapIndexed { index, char ->
                (if (char == 'X') 10 else char.digitToInt()) * (10 - index)
            }.sum() % 11 == 0
        }
        13 -> {
            if (!value.all(Char::isDigit)) false
            else value.mapIndexed { index, char ->
                char.digitToInt() * if (index % 2 == 0) 1 else 3
            }.sum() % 10 == 0
        }
        else -> false
    }

    fun validEditionIdentifiers(isbn: String, asin: String): Boolean =
        (isbn.isBlank() || normaliseIsbn(isbn) != null) &&
            (asin.isBlank() || normaliseAsin(asin) != null)

    /** ASINs are opaque ten-character identifiers, not ISBNs by assumption. */
    fun normaliseAsin(value: String): String? {
        val candidate = value.trim().uppercase()
        return candidate.takeIf { it.matches(Regex("[A-Z0-9]{10}")) && !isValidIsbn(it) }
    }
}
