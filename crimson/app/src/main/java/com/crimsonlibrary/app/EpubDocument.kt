package com.crimsonlibrary.app

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.net.URI
import java.util.zip.ZipFile

/** Offline EPUB subset: spine-ordered XHTML, local images and a chapter-level TOC.
 * No scripts, external resources or executable HTML are loaded. Not a full EPUB renderer. */
data class EpubPage(val text: String = "", val heading: Boolean = false, val imagePath: String? = null)
data class EpubChapter(val title: String, val pages: List<EpubPage>)
data class EpubDocument(val chapters: List<EpubChapter>) {
    fun normalize(position: Int): Pair<Int, Int> {
        val c = (position.coerceAtLeast(0) / 10000).coerceIn(0, chapters.lastIndex)
        val p = (position.coerceAtLeast(0) % 10000).coerceIn(0, chapters[c].pages.lastIndex)
        return c to p
    }
    fun position(chapter: Int, page: Int) = chapter * 10000 + page
    fun progress(chapter: Int, page: Int): Int {
        val total = chapters.sumOf { it.pages.size }
        val before = chapters.take(chapter).sumOf { it.pages.size }
        return ((before + page + 1) * 100 / total).coerceIn(1, 100)
    }
}

object EpubLoader {
    private const val MAX_XML = 2 * 1024 * 1024
    private const val MAX_TOTAL = 24 * 1024 * 1024
    private const val MAX_IMAGE = 8 * 1024 * 1024
    private fun read(zip: ZipFile, path: String, limit: Int): ByteArray {
        val entry = zip.getEntry(path) ?: error("Missing EPUB resource: $path")
        require(!entry.isDirectory && entry.size in 0..limit.toLong()) { "EPUB resource is too large or has unknown size" }
        return zip.getInputStream(entry).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (n == 0) continue
                require(out.size().toLong() + n <= limit) { "EPUB resource exceeds limit" }
                out.write(buffer, 0, n)
            }
            out.toByteArray().also { require(it.size.toLong() == entry.size) { "Incomplete EPUB resource" } }
        }
    }
    private fun resolve(base: String, href: String): String {
        val uri = URI(href)
        require(!uri.isAbsolute && uri.rawAuthority == null && uri.rawQuery == null && !href.startsWith('/')) { "External EPUB resource is unsupported" }
        val path = URI("/" + base).resolve(URI(null, null, uri.path, null)).normalize().path
        require(path.startsWith('/') && !path.contains('\\') && !path.split('/').contains("..")) { "Unsafe EPUB path" }
        return path.removePrefix("/")
    }
    fun image(file: File, path: String): ByteArray = ZipFile(file).use { read(it, path, MAX_IMAGE) }
    fun load(file: File): EpubDocument = ZipFile(file).use { zip ->
        require(zip.size() <= 10000) { "EPUB has too many resources" }
        val container = Jsoup.parse(read(zip, "META-INF/container.xml", MAX_XML).toString(Charsets.UTF_8), "", Parser.xmlParser())
        val opf = resolve("", container.getElementsByTag("rootfile").firstOrNull()?.attr("full-path")?.takeIf { it.isNotBlank() } ?: error("EPUB package not found"))
        val packageDoc = Jsoup.parse(read(zip, opf, MAX_XML).toString(Charsets.UTF_8), "", Parser.xmlParser())
        val manifest = packageDoc.allElements.asSequence().filter { it.tagName().substringAfter(':') == "item" }.associateBy { it.attr("id") }
        val refs = packageDoc.allElements.asSequence().filter { it.tagName().substringAfter(':') == "itemref" }.toList()
        require(refs.isNotEmpty() && refs.size <= 1000) { "Unsupported EPUB spine" }
        val navNames = mutableMapOf<String, String>()
        manifest.values.firstOrNull { it.attr("properties").split(Regex("\\s+")).contains("nav") }?.let { nav ->
            runCatching {
                val navPath = resolve(opf, nav.attr("href"))
                val html = Jsoup.parse(read(zip, navPath, MAX_XML).toString(Charsets.UTF_8))
                html.select("nav a[href]").forEach { a ->
                    runCatching { resolve(navPath, a.attr("href")) }.getOrNull()?.let { path ->
                        if (a.text().isNotBlank()) navNames.putIfAbsent(path, a.text().take(200))
                    }
                }
            }
        }
        var totalBytes = 0L
        val chapters = refs.mapIndexed { index, ref ->
            val item = manifest[ref.attr("idref")] ?: error("EPUB spine references a missing resource")
            val media = item.attr("media-type")
            require(media == "application/xhtml+xml" || media == "text/html") { "Unsupported EPUB chapter type: $media" }
            val path = resolve(opf, item.attr("href"))
            val data = read(zip, path, MAX_XML)
            totalBytes += data.size
            require(totalBytes <= MAX_TOTAL) { "EPUB text exceeds reader limit" }
            val html = Jsoup.parse(data.toString(Charsets.UTF_8))
            html.select("script,style,iframe,object,embed,svg").remove()
            val body = html.body() ?: error("Chapter has no body")
            val title = navNames[path] ?: body.selectFirst("h1,h2,h3")?.text()?.take(200)?.takeIf { it.isNotBlank() } ?: "Chapter ${index + 1}"
            val pages = mutableListOf<EpubPage>()
            val content = body.select("h1,h2,h3,h4,h5,h6,p,li,blockquote,pre,img")
            for (element in content) {
                if (element.tagName() == "img") {
                    val source = element.attr("src")
                    val imagePath = runCatching { resolve(path, source) }.getOrNull()
                    if (imagePath != null && zip.getEntry(imagePath) != null) pages += EpubPage(imagePath = imagePath)
                } else {
                    // Ignore nested blocks already represented by their parent to avoid duplicating text.
                    if (element.parents().any { it != body && it.tagName() in setOf("p", "li", "blockquote", "pre") }) continue
                    val text = element.text().trim()
                    if (text.isNotBlank()) {
                        var remaining = text
                        while (remaining.isNotEmpty()) {
                            var end = minOf(remaining.length, 1100)
                            if (end < remaining.length) {
                                val boundary = remaining.lastIndexOf(' ', end)
                                if (boundary > end / 2) end = boundary
                            }
                            pages += EpubPage(remaining.substring(0, end).trim(), element.tagName().matches(Regex("h[1-6]")))
                            remaining = remaining.substring(end).trimStart()
                            require(pages.size < 10000) { "EPUB chapter has too many pages" }
                        }
                    }
                }
            }
            require(pages.isNotEmpty()) { "Chapter ${index + 1} has no readable text or images" }
            val combined = mutableListOf<EpubPage>()
            pages.forEach { part ->
                val previous = combined.lastOrNull()
                if (!part.heading && part.imagePath == null && previous != null && !previous.heading && previous.imagePath == null && previous.text.length + part.text.length + 2 <= 1100) {
                    combined[combined.lastIndex] = previous.copy(text = previous.text + "\n\n" + part.text)
                } else combined += part
            }
            EpubChapter(title, combined)
        }
        EpubDocument(chapters)
    }
}
