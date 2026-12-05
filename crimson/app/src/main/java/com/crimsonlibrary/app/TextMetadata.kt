package com.crimsonlibrary.app

import org.jsoup.Jsoup
import java.io.File

/** Conservative metadata extraction for standalone text and HTML documents. */
object TextMetadata {
    private fun clean(value: String?): String? = value?.replace(Regex("\\s+"), " ")?.trim()
        ?.take(5000)?.takeIf { it.isNotBlank() }

    fun html(file: File): ExtractedMetadata {
        val document = Jsoup.parse(file, "UTF-8")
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
            ?: clean(document.body()?.text())?.take(1200)
        return ExtractedMetadata(title = title, author = author, description = description)
    }

    fun plainText(file: File): ExtractedMetadata {
        val text = file.bufferedReader(Charsets.UTF_8).use { it.readText().take(2_000_000) }
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        val first = lines.firstOrNull()
        val title = first?.takeIf { it.length <= 180 && !it.endsWith(".") }
        val description = clean(lines.drop(if (title == null) 0 else 1).take(8).joinToString(" "))?.take(1200)
            ?: clean(text)?.take(1200)
        return ExtractedMetadata(title = title, description = description)
    }
}
