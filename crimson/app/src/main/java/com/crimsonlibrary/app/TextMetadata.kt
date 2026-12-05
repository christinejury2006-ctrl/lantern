package com.crimsonlibrary.app

import org.jsoup.Jsoup
import java.io.File

/** Conservative, bounded metadata extraction for standalone text and HTML documents. */
object TextMetadata {
    private const val INPUT_LIMIT = 2 * 1024 * 1024

    private fun clean(value: String?): String? = value?.replace(Regex("\\s+"), " ")?.trim()
        ?.take(5000)?.takeIf { it.isNotBlank() }

    private fun readPrefix(file: File): String = file.inputStream().buffered().use { input ->
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (output.size() < INPUT_LIMIT) {
            val count = input.read(buffer, 0, minOf(buffer.size, INPUT_LIMIT - output.size()))
            if (count < 0) break
            if (count > 0) output.write(buffer, 0, count)
        }
        output.toByteArray().toString(Charsets.UTF_8)
    }

    fun html(file: File): ExtractedMetadata {
        val document = Jsoup.parse(readPrefix(file))
        fun meta(vararg keys: String): String? {
            for (key in keys) {
                val element = document.selectFirst("meta[name=$key], meta[property=$key], meta[itemprop=$key]")
                clean(element?.attr("content"))?.let { return it }
            }
            return null
        }
        val title = clean(meta("og:title", "twitter:title") ?: document.title())
            ?: clean(document.selectFirst("h1")?.text())
        val author = meta("author", "dc.creator", "article:author", "og:article:author")
        val description = meta("description", "og:description", "twitter:description", "dc.description")
            ?: clean(document.body()?.clone()?.apply { select("h1,h2").remove() }?.text())?.take(1200)
        val rawIsbn = meta("isbn", "dc.identifier", "book:isbn", "citation_isbn")
        val isbn = rawIsbn?.let(CatalogueRules::normaliseIsbn)
        val asin = meta("asin", "amazon:asin")?.let(CatalogueRules::normaliseAsin)
        val publisher = meta("publisher", "dc.publisher", "citation_publisher")
        val publicationDate = meta("date", "dc.date", "article:published_time", "citation_publication_date")
        val language = (meta("language", "dc.language") ?: document.selectFirst("html")?.attr("lang"))
            ?.lowercase()?.takeIf { it.matches(Regex("[a-z]{2,3}(?:-[a-z0-9]{2,8})*")) }
        return ExtractedMetadata(
            title = title, author = author, description = description, isbn = isbn, asin = asin,
            publisher = publisher, publicationDate = publicationDate, language = language
        )
    }

    fun plainText(file: File): ExtractedMetadata {
        val text = readPrefix(file)
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        val first = lines.firstOrNull()
        val title = first?.takeIf { it.length <= 180 && !it.endsWith(".") }
        val description = clean(lines.drop(if (title == null) 0 else 1).take(8).joinToString(" "))?.take(1200)
            ?: clean(text)?.take(1200)
        return ExtractedMetadata(title = title, description = description)
    }
}
