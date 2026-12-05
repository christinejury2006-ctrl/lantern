package com.crimsonlibrary.app

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

/** Bounded DOCX text extraction. No macros, external relationships or remote resources are loaded. */
object DocxDocument {
    data class Run(val text: String, val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false, val sizePt: Float? = null, val link: String? = null)
    data class Paragraph(val text: String, val heading: Int = 0, val listLevel: Int? = null, val listLabel: String? = null, val runs: List<Run> = emptyList(), val alignment: String = "left", val images: List<String> = emptyList())
    sealed class Block { abstract val start: Int
        data class Text(override val start: Int) : Block()
        data class TableRow(override val start: Int, val cells: List<List<Int>>) : Block()
    }
    data class Document(val paragraphs: List<Paragraph>, val title: String?, val author: String?, val blocks: List<Block> = paragraphs.indices.map { Block.Text(it) }, val images: Map<String, ByteArray> = emptyMap(), val anchors: Map<String, Int> = emptyMap())
    private const val LIMIT = 8 * 1024 * 1024
    private fun local(element: Element) = element.tagName().substringAfter(':')
    private fun attr(element: Element?, name: String): String = element?.attributes()?.asList()?.firstOrNull { it.key.substringAfter(':') == name }?.value.orEmpty()
    private fun children(element: Element, name: String) = element.children().toList().filter { local(it) == name }
    private fun descendants(element: Element, name: String) = element.allElements.toList().filter { local(it) == name }
    private fun text(zip: ZipFile, name: String, required: Boolean = false): String? {
        val entry = zip.getEntry(name) ?: if (required) error("DOCX is missing $name") else return null
        require(!entry.isDirectory && entry.size in 0..LIMIT.toLong()) { "DOCX content is too large or size is unavailable" }
        val data = zip.getInputStream(entry).use { input ->
            val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
            while (true) { val n = input.read(buffer); if (n < 0) break; if (n == 0) continue; require(out.size().toLong() + n <= LIMIT) { "DOCX content exceeds limit" }; out.write(buffer, 0, n) }
            out.toByteArray()
        }
        require(data.size.toLong() == entry.size) { "Incomplete DOCX content" }
        return data.toString(Charsets.UTF_8)
    }
    private fun xml(value: String) = Jsoup.parse(value, "", Parser.xmlParser())
    fun read(file: File): Document = ZipFile(file).use { zip ->
        require(zip.size() <= 10000) { "DOCX has too many entries" }
        val contentTypes = text(zip, "[Content_Types].xml", true)!!
        require(contentTypes.contains("application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml")) { "Not a supported DOCX document" }
        val doc = xml(text(zip, "word/document.xml", true)!!)
        val body = descendants(doc, "body").firstOrNull() ?: error("DOCX document body is missing")
        val styles = text(zip, "word/styles.xml")?.let(::xml)
        val headingStyles = mutableMapOf<String, Int>()
        styles?.let { root -> descendants(root, "style").forEach { style ->
            val id = attr(style, "styleId")
            val label = attr(children(style, "name").firstOrNull(), "val")
            val level = Regex("(?i)^heading\\s*([1-6])$").find(label)?.groupValues?.get(1)?.toIntOrNull()
                ?: descendants(style, "outlineLvl").firstOrNull()?.let { attr(it, "val").toIntOrNull()?.plus(1) }
            if (id.isNotBlank() && level != null && level in 1..6) headingStyles[id] = level
        } }
        val numbering = text(zip, "word/numbering.xml")?.let(::xml)
        val abstractFormats = mutableMapOf<Pair<String, Int>, String>()
        val numToAbstract = mutableMapOf<String, String>()
        numbering?.let { root ->
            descendants(root, "abstractNum").forEach { abstract ->
                val id = attr(abstract, "abstractNumId")
                children(abstract, "lvl").forEach { lvl ->
                    val index = attr(lvl, "ilvl").toIntOrNull() ?: 0
                    abstractFormats[id to index] = attr(children(lvl, "numFmt").firstOrNull(), "val")
                }
            }
            descendants(root, "num").forEach { num -> numToAbstract[attr(num, "numId")] = attr(children(num, "abstractNumId").firstOrNull(), "val") }
        }
        val relations = mutableMapOf<String, Pair<String, Boolean>>()
        text(zip, "word/_rels/document.xml.rels")?.let(::xml)?.let { rels ->
            descendants(rels, "Relationship").forEach { rel ->
                val id = attr(rel, "Id"); val target = attr(rel, "Target")
                if (id.isNotEmpty()) relations[id] = target to attr(rel, "TargetMode").equals("External", true)
            }
        }
        val counters = mutableMapOf<Pair<String, Int>, Int>()
        val elements = descendants(body, "p")
        require(elements.size <= 50000) { "DOCX has too many paragraphs" }
        val indexByElement = java.util.IdentityHashMap<Element, Int>()
        elements.forEachIndexed { index, element -> indexByElement[element] = index }
        val anchors = mutableMapOf<String, Int>()
        elements.forEachIndexed { index, paragraph ->
            descendants(paragraph, "bookmarkStart").forEach { bookmark ->
                val name = attr(bookmark, "name")
                if (name.isNotBlank() && name.length <= 256) anchors.putIfAbsent(name, index)
            }
        }
        val paragraphs = elements.map { p ->
            val props = children(p, "pPr").firstOrNull()
            val style = attr(props?.let { children(it, "pStyle").firstOrNull() }, "val")
            val heading = headingStyles[style] ?: Regex("(?i)^heading([1-6])$").find(style)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val numPr = props?.let { children(it, "numPr").firstOrNull() }
            val numId = attr(numPr?.let { children(it, "numId").firstOrNull() }, "val")
            val level = if (numId.isNotEmpty() && numId != "0") attr(numPr?.let { children(it, "ilvl").firstOrNull() }, "val").toIntOrNull()?.coerceIn(0, 8) ?: 0 else null
            val content = StringBuilder()
            p.allElements.forEach { e -> when (local(e)) {
                "t" -> content.append(e.wholeText())
                "tab" -> content.append('\t')
                "br", "cr" -> content.append('\n')
            } }
            fun enabled(properties: Element?, name: String): Boolean {
                val value = properties?.let { children(it, name).firstOrNull() } ?: return false
                return attr(value, "val").lowercase() !in setOf("0", "false", "off", "none")
            }
            val runs = descendants(p, "r").mapNotNull { run ->
                val runText = StringBuilder()
                run.allElements.forEach { element -> when (local(element)) {
                    "t" -> runText.append(element.wholeText())
                    "tab" -> runText.append('\t')
                    "br", "cr" -> runText.append('\n')
                } }
                if (runText.isEmpty()) null else {
                    val properties = children(run, "rPr").firstOrNull()
                    val underline = properties?.let { children(it, "u").firstOrNull() }
                        ?.let { attr(it, "val").lowercase() !in setOf("none", "0", "false") } ?: false
                    val size = properties?.let { children(it, "sz").firstOrNull() }?.let { attr(it, "val").toFloatOrNull()?.div(2) }?.takeIf { it in 6f..72f }
                    val hyperlink = run.parents().firstOrNull { local(it) == "hyperlink" }
                    val anchor = hyperlink?.let { attr(it, "anchor") }.orEmpty()
                    val target = if (anchor.isNotBlank() && anchor.length <= 256 && hyperlink?.let { attr(it, "id") }.isNullOrBlank()) "#$anchor" else
                        hyperlink?.let { relations[attr(it, "id")] }?.takeIf { it.second }?.first
                            ?.takeIf { runCatching { java.net.URI(it).scheme?.lowercase() in setOf("http", "https", "mailto") }.getOrDefault(false) }
                    Run(runText.toString(), enabled(properties, "b"), enabled(properties, "i"), underline, size, target)
                }
            }
            val label = level?.let { depth ->
                val format = abstractFormats[numToAbstract[numId] to depth]
                if (format == "decimal") {
                    counters.keys.filter { it.first == numId && it.second > depth }.toList().forEach { counters.remove(it) }
                    val key = numId to depth; val next = (counters[key] ?: 0) + 1; counters[key] = next; "$next."
                } else "•"
            }
            val alignment = props?.let { children(it, "jc").firstOrNull() }?.let { attr(it, "val") }.orEmpty()
            val imageIds = descendants(p, "blip").map { attr(it, "embed") }.filter { it.isNotEmpty() }
            Paragraph(content.toString(), heading, level, label, runs, alignment, imageIds)
        }
        val blocks = mutableListOf<Block>()
        fun collect(parent: Element, depth: Int) {
            require(depth <= 128) { "DOCX structure is too deeply nested" }
            parent.children().forEach { child -> when (local(child)) {
                "p" -> indexByElement[child]?.let { blocks.add(Block.Text(it)) }
                "tbl" -> children(child, "tr").forEach { row ->
                    val cellElements = children(row, "tc")
                    require(cellElements.size <= 40) { "DOCX table has too many columns" }
                    val cells = cellElements.map { cell -> descendants(cell, "p").mapNotNull { indexByElement[it] } }
                    val first = cells.flatten().minOrNull()
                    if (first != null) blocks.add(Block.TableRow(first, cells))
                }
                else -> collect(child, depth + 1)
            } }
        }
        collect(body, 0)
        require(blocks.size <= 50000) { "DOCX has too many document blocks" }
        val images = mutableMapOf<String, ByteArray>()
        var imageTotal = 0L
        paragraphs.flatMap { it.images }.distinct().take(512).forEach { id ->
            val rel = relations[id]
            if (rel != null && !rel.second) {
                val target = rel.first
                val segments = target.split('/')
                if (!target.startsWith('/') && segments.all { it.isNotEmpty() && it != "." && it != ".." && !it.contains('\\') } && target.startsWith("media/")) {
                    val entry = zip.getEntry("word/$target")
                    if (entry != null && !entry.isDirectory && entry.size in 1..(8L * 1024 * 1024) && imageTotal + entry.size <= 32L * 1024 * 1024) {
                        val data = zip.getInputStream(entry).use { input ->
                            val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
                            while (true) { val n = input.read(buffer); if (n < 0) break; if (n == 0) continue; require(out.size().toLong() + n <= entry.size); out.write(buffer, 0, n) }
                            out.toByteArray()
                        }
                        require(data.size.toLong() == entry.size) { "Incomplete DOCX image" }
                        imageTotal += data.size; images[id] = data
                    }
                }
            }
        }
        require(paragraphs.isNotEmpty()) { "DOCX has no readable paragraphs" }
        val core = text(zip, "docProps/core.xml")?.let(::xml)
        fun metadata(name: String): String? = core?.let { descendants(it, name).firstOrNull()?.text()?.trim()?.take(500)?.takeIf(String::isNotBlank) }
        Document(paragraphs, metadata("title"), metadata("creator"), blocks, images, anchors)
    }
}
