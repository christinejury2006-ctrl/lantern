package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.net.URI
import java.util.zip.ZipFile

/** Bounded, best-effort metadata; validation is deliberately not a guarantee of a complete book. */
data class ExtractedMetadata(val title: String? = null, val author: String? = null, val description: String? = null, val coverPath: String? = null, val isbn: String? = null, val asin: String? = null, val publisher: String? = null, val publicationDate: String? = null, val language: String? = null)

object BookMetadata {
    private const val XML_LIMIT = 1024 * 1024
    private const val IMAGE_LIMIT = 8 * 1024 * 1024
    private fun bytes(zip: ZipFile, name: String, limit: Int): ByteArray {
        val entry = zip.getEntry(name) ?: error("EPUB is missing $name")
        require(!entry.isDirectory && entry.size in 0..limit.toLong()) { "EPUB entry too large or size unavailable" }
        return zip.getInputStream(entry).use { input ->
            val data = input.readBytesBounded(limit)
            require(data.size.toLong() == entry.size) { "Incomplete EPUB entry" }
            data
        }
    }
    private fun java.io.InputStream.readBytesBounded(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            if (n == 0) continue
            require(output.size().toLong() + n <= limit) { "EPUB entry exceeds limit" }
            output.write(buf, 0, n)
        }
        return output.toByteArray()
    }
    private fun resolve(base: String, href: String): String {
        val uri = URI(href)
        require(!uri.isAbsolute && uri.rawAuthority == null && uri.rawQuery == null && uri.rawFragment == null && !href.startsWith('/')) { "Invalid EPUB path" }
        val resolved = URI("/" + base).resolve(uri).normalize().path
        require(resolved.startsWith('/') && !resolved.contains("\\") && !resolved.split('/').contains("..")) { "Invalid EPUB path" }
        return resolved.removePrefix("/")
    }
    private fun coverBitmap(data: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth.toLong() * bounds.outHeight > 100_000_000L) return null
        var sample = 1
        while (bounds.outWidth / sample > 600 || bounds.outHeight / sample > 900) sample *= 2
        return BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
    private fun saveCover(root: File, id: String, bitmap: Bitmap?): String? {
        if (bitmap == null) return null
        return try {
            require(id.matches(Regex("[0-9a-fA-F-]{36}")))
            val dir = File(root, "covers").apply { mkdirs() }
            val temp = File(dir, ".$id.tmp")
            val dest = File(dir, "$id.png")
            temp.outputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 90, output))
                output.fd.sync()
            }
            check(temp.renameTo(dest))
            "covers/$id.png"
        } finally { bitmap.recycle() }
    }
    fun extract(file: File, format: String, root: File, id: String): ExtractedMetadata = when (format) {
        "HTML" -> TextMetadata.html(file)
        "TXT" -> TextMetadata.plainText(file)
        "PDF" -> {
            val bitmap = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    require(renderer.pageCount > 0) { "PDF has no readable pages" }
                    renderer.openPage(0).use { page ->
                        val width = 400
                        val height = (width.toFloat() * page.height / page.width).toInt().coerceIn(1, 800)
                        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(android.graphics.Color.WHITE)
                            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                }
            }
            ExtractedMetadata(coverPath = runCatching { saveCover(root, id, bitmap) }.getOrNull())
        }
        "HTML" -> {
            if (file.length() !in 1..HtmlDocument.MAX_DOCUMENT_BYTES) ExtractedMetadata() else {
                val doc = Jsoup.parse(file, "UTF-8")
                fun meta(name: String) = doc.selectFirst("meta[name=$name]")?.attr("content")?.trim()?.take(500)?.takeIf { it.isNotEmpty() }
                ExtractedMetadata(title = doc.title().trim().take(500).takeIf { it.isNotEmpty() }, author = meta("author"), description = meta("description"))
            }
        }
        "HTML_BUNDLE" -> ExtractedMetadata(title = HtmlBundle.inspect(file).title)
        "MOBI" -> MobiDocument.read(file).let { ExtractedMetadata(title = it.title, author = it.author) }
        "DOCX" -> DocxDocument.read(file).let { ExtractedMetadata(title = it.title, author = it.author) }
        "EPUB" -> ZipFile(file).use { zip ->
            require(zip.size() <= 10000) { "EPUB has too many entries" }
            val container = Jsoup.parse(bytes(zip, "META-INF/container.xml", XML_LIMIT).toString(Charsets.UTF_8), "", Parser.xmlParser())
            val packagePath = container.getElementsByTag("rootfile").firstOrNull()?.attr("full-path")?.takeIf { it.isNotBlank() } ?: error("EPUB package not found")
            val opf = resolve("", packagePath)
            val doc = Jsoup.parse(bytes(zip, opf, XML_LIMIT).toString(Charsets.UTF_8), "", Parser.xmlParser())
            fun text(local: String): String? = doc.allElements.firstOrNull { it.tagName().substringAfter(':') == local }?.text()?.trim()?.take(5000)?.takeIf { it.isNotBlank() }
            val items = doc.allElements.asSequence().filter { it.tagName().substringAfter(':') == "item" }.associateBy { it.attr("id") }
            val spine = doc.allElements.asSequence().filter { it.tagName().substringAfter(':') == "itemref" }.toList()
            require(spine.isNotEmpty()) { "EPUB has no reading spine" }
            spine.forEach { ref ->
                val item = items[ref.attr("idref")] ?: error("EPUB spine references a missing item")
                val path = resolve(opf, item.attr("href"))
                require(zip.getEntry(path) != null) { "EPUB is missing a reading section" }
            }
            val coverId = doc.allElements.firstOrNull { it.tagName().substringAfter(':') == "meta" && it.attr("name").equals("cover", true) }?.attr("content")
            val cover = items.values.firstOrNull { it.attr("properties").split(Regex("\\s+")).contains("cover-image") } ?: coverId?.let { items[it] }
            val coverPath = cover?.let { item ->
                runCatching {
                    val image = bytes(zip, resolve(opf, item.attr("href")), IMAGE_LIMIT)
                    saveCover(root, id, coverBitmap(image))
                }.getOrNull()
            }
            val identifiers = doc.allElements.asSequence()
                .filter { it.tagName().substringAfter(':') == "identifier" }
                .map { it.text().trim().take(256) }
                .filter { it.isNotBlank() }.toList()
            val isbn = identifiers.asSequence().mapNotNull(CatalogueRules::normaliseIsbn).firstOrNull()
            val asin = identifiers.asSequence().mapNotNull(CatalogueRules::normaliseAsin).firstOrNull { it != isbn }
            val language = text("language")?.lowercase()?.takeIf { it.length in 2..12 }
            ExtractedMetadata(
                title = text("title"), author = text("creator"), description = text("description"),
                coverPath = coverPath, isbn = isbn, asin = asin, publisher = text("publisher"),
                publicationDate = text("date"), language = language
            )
        }
        else -> ExtractedMetadata()
    }
}
